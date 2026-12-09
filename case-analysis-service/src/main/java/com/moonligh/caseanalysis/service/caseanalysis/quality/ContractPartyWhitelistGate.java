package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 主体白名单：正文 NER 碎片不得进入原被告；仅签约页/盖章页/用户确认可入最终列表。
 */
public final class ContractPartyWhitelistGate {

    public static final Set<String> ALLOWED_SOURCE_TYPES = Set.of(
            "CONTRACT_SIGNATORY",
            "SEAL_PAGE",
            "USER_CONFIRMED");

    private ContractPartyWhitelistGate() {}

    public record PartyCandidate(String name, String sourceType, String role) {}

    /**
     * @param residualPollution 清洗后最终列表仍含非白名单主体（质量门禁应失败）
     * @param cleanedPollution 曾检出并剔除正文碎片（审计用；最终列表已干净时不应让质量分归零）
     */
    public record GateResult(
            List<CriticalDefect> defects, boolean residualPollution, boolean cleanedPollution) {
        /** 兼容旧调用：仅 residual 视为质量意义的污染。 */
        public boolean polluted() {
            return residualPollution;
        }
    }

    /**
     * 过滤 snap 中的原被告，移除非白名单主体。
     * 清洗成功后 {@link GateResult#polluted()} 为 false；仅最终列表仍脏时为 true。
     */
    public static GateResult validate(CaseOrganizeSnapshot snap, List<PartyCandidate> candidates) {
        if (snap == null) {
            return new GateResult(List.of(), false, false);
        }
        LinkedHashSet<String> allowed = new LinkedHashSet<>();
        LinkedHashSet<String> pollutedNames = new LinkedHashSet<>();
        if (candidates != null) {
            for (PartyCandidate c : candidates) {
                if (c == null || !StringUtils.hasText(c.name())) {
                    continue;
                }
                String name = OrganizePartyClaimSanitizer.cleanName(c.name());
                if (!StringUtils.hasText(name)) {
                    continue;
                }
                String source = c.sourceType() == null ? "" : c.sourceType().trim().toUpperCase(Locale.ROOT);
                if (ALLOWED_SOURCE_TYPES.contains(source)) {
                    allowed.add(name);
                } else {
                    pollutedNames.add(name);
                }
            }
        }

        List<String> beforePlaintiffs = copy(snap.getPlaintiffs());
        List<String> beforeDefendants = copy(snap.getDefendants());

        List<String> cleanPlaintiffs = filterAllowed(beforePlaintiffs, allowed, pollutedNames);
        List<String> cleanDefendants = filterAllowed(beforeDefendants, allowed, pollutedNames);
        snap.setPlaintiffs(cleanPlaintiffs);
        snap.setDefendants(cleanDefendants);

        boolean cleaned = !pollutedNames.isEmpty()
                || removedPollution(beforePlaintiffs, cleanPlaintiffs)
                || removedPollution(beforeDefendants, cleanDefendants);
        // 最终列表中仍有未入白名单的名称才算 residual（allowed 为空时 filter 不剔除，需再判）
        boolean residual = hasResidualPollution(cleanPlaintiffs, cleanDefendants, allowed);

        List<CriticalDefect> defects = new ArrayList<>();
        if (cleaned || residual) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.PARTY_POLLUTION)
                    .severity(residual ? "CRITICAL" : "WARNING")
                    .fieldPath("parties")
                    .message(residual
                            ? "主体列表仍存在正文碎片污染"
                            : "主体列表曾含正文碎片，已按白名单清洗")
                    .sourceRefs(new ArrayList<>(pollutedNames))
                    .reRunHint("经签约页/盖章页/用户确认后再写入当事人")
                    .build());
        }
        return new GateResult(defects, residual, cleaned);
    }

    /**
     * 无显式候选时：保留已清洗名称，并将无法从 sync 材料锚定的主体视为污染剔除。
     * 保守策略——sync 为空则只跑 {@link OrganizePartyClaimSanitizer}，不滥报污染。
     */
    public static GateResult validate(CaseOrganizeSnapshot snap, CaseSyncSnapshot sync) {
        if (snap == null) {
            return new GateResult(List.of(), false, false);
        }
        OrganizePartyClaimSanitizer.sanitize(snap);
        List<PartyCandidate> inferred = inferCandidates(snap, sync);
        if (inferred.isEmpty()) {
            return new GateResult(List.of(), false, false);
        }
        return validate(snap, inferred);
    }

    static List<PartyCandidate> inferCandidates(CaseOrganizeSnapshot snap, CaseSyncSnapshot sync) {
        List<PartyCandidate> out = new ArrayList<>();
        if (snap == null) {
            return out;
        }
        // 用户陈述中出现的主体视为 USER_CONFIRMED（用户侧确认）；支持双向包含。
        String summary = sync == null || sync.getSummary() == null ? "" : sync.getSummary();
        for (String name : copy(snap.getPlaintiffs())) {
            String source = confirmedBySummary(summary, name) ? "USER_CONFIRMED" : "BODY_NER";
            out.add(new PartyCandidate(name, source, "PLAINTIFF"));
        }
        for (String name : copy(snap.getDefendants())) {
            String source = confirmedBySummary(summary, name) ? "USER_CONFIRMED" : "BODY_NER";
            out.add(new PartyCandidate(name, source, "DEFENDANT"));
        }
        return out;
    }

    static boolean confirmedBySummary(String summary, String name) {
        if (!StringUtils.hasText(summary) || !StringUtils.hasText(name)) {
            return false;
        }
        String n = name.trim();
        if (summary.contains(n)) {
            return true;
        }
        // 陈述用简称、模型输出全称（或相反）时做双向包含。
        if (n.length() >= 4 && summary.length() >= 4) {
            for (String token : summary.split("[，。；、\\s]+")) {
                String t = token.trim();
                if (t.length() >= 4 && (n.contains(t) || t.contains(n))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasResidualPollution(
            List<String> plaintiffs, List<String> defendants, Set<String> allowed) {
        if (allowed == null || allowed.isEmpty()) {
            return false;
        }
        for (String name : plaintiffs == null ? List.<String>of() : plaintiffs) {
            if (StringUtils.hasText(name) && !allowed.contains(name)) {
                return true;
            }
        }
        for (String name : defendants == null ? List.<String>of() : defendants) {
            if (StringUtils.hasText(name) && !allowed.contains(name)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> filterAllowed(
            List<String> raw, Set<String> allowed, Set<String> pollutedNames) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String item : raw) {
            String name = OrganizePartyClaimSanitizer.cleanName(item);
            if (!StringUtils.hasText(name)) {
                continue;
            }
            if (allowed.isEmpty()) {
                // 无候选白名单时不剔除（避免空跑误伤）；显式候选路径总会传入 allowed。
                out.add(name);
                continue;
            }
            if (allowed.contains(name)) {
                out.add(name);
            } else {
                pollutedNames.add(name);
            }
        }
        return out;
    }

    private static boolean removedPollution(List<String> before, List<String> after) {
        LinkedHashSet<String> remaining = new LinkedHashSet<>(after == null ? List.of() : after);
        for (String b : before == null ? List.<String>of() : before) {
            String name = OrganizePartyClaimSanitizer.cleanName(b);
            if (StringUtils.hasText(name) && !remaining.contains(name)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> copy(List<String> in) {
        return in == null ? new ArrayList<>() : new ArrayList<>(in);
    }
}
