package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/**
 * 梳理落库前：清理 facts 中冲突/缺口行并迁移为 PendingCheck；待核项由 {@link PendingCheckMerger} 统一维护。
 */
@Log4j2
public final class OrganizeFactSeedGuard {

    private static final Pattern PENDING_LINE = Pattern.compile("^(冲突与待核|冲突信息|待核|OCR|缺附件|签章空白).*$");

    /** 合同关键事实：同义即算覆盖，避免「已支付」漏检「付款」。 */
    private static final String[][] CONTRACT_SEED_GROUPS = {
        {"付款", "支付", "给付", "价款", "货款", "报酬"},
        {"验收", "到货", "交付", "交货", "供货"},
        {"质保", "保修", "保证期"},
        {"欠", "尚欠", "未付", "欠付", "逾期"},
        {"抗辩", "辩称", "拒付", "未支付", "主张未"}
    };

    /** 侵权构成要件：行为、损害、因果关系、过错/免责、责任主体、损失依据。 */
    private static final String[][] TORT_SEED_GROUPS = {
        {"侵权行为", "碰撞", "殴打", "坠落", "泄漏", "伤害", "损坏", "事故"},
        {"损害", "受伤", "死亡", "维修", "医疗", "财产损失", "伤残"},
        {"因果关系", "导致", "造成", "鉴定", "关联"},
        {"过错", "责任", "过失", "故意", "免责", "过错比例"},
        {"责任主体", "雇主", "用人单位", "管理人", "平台", "生产者", "销售者", "车主"},
        {"损失依据", "医疗费", "误工", "护理", "维修费", "发票", "票据", "费用"}
    };

    private OrganizeFactSeedGuard() {}

    public static void apply(CaseOrganizeSnapshot snap) {
        if (snap == null) {
            return;
        }
        List<PendingCheck> before = snap.getPendingCheckItems() == null
                ? List.of() : new ArrayList<>(snap.getPendingCheckItems());
        normalizeAndMigrateFacts(snap);
        PendingCheckMerger.normalizeSnapshot(snap);
        enrichMissingKeyElements(snap);
        PendingCheckMerger.logMergeStage("OrganizeFactSeedGuard", null, snap.getOrganizeMode(), before, snap.getPendingCheckItems());
    }

    /**
     * 单遍扫描：冲突/OCR/缺附件行迁移为 PendingCheck 后从 facts 移除；其余行保留。
     */
    static void normalizeAndMigrateFacts(CaseOrganizeSnapshot snap) {
        if (snap == null) {
            return;
        }
        List<String> facts = snap.getFacts() == null ? new ArrayList<>() : new ArrayList<>(snap.getFacts());
        List<PendingCheck> migrated = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        for (String f : facts) {
            if (!StringUtils.hasText(f)) {
                continue;
            }
            String t = f.trim();
            if (t.startsWith("OCR") || t.startsWith("缺附件")) {
                migrated.add(PendingCheckFactory.userInputRequired(t, "OrganizeFactSeedGuard"));
                continue;
            }
            if (PENDING_LINE.matcher(t).matches() || t.contains("冲突与待核")) {
                migrated.add(PendingCheckFactory.conflict(t, "OrganizeFactSeedGuard"));
                continue;
            }
            kept.add(t);
        }
        snap.setFacts(kept);
        if (!migrated.isEmpty()) {
            snap.setPendingCheckItems(PendingCheckMerger.merge(snap.getPendingCheckItems(), migrated));
        }
    }

    /** @deprecated 使用 {@link #normalizeAndMigrateFacts(CaseOrganizeSnapshot)} */
    public static void normalizeFacts(CaseOrganizeSnapshot snap) {
        normalizeAndMigrateFacts(snap);
    }

    /** @deprecated 已合并进 {@link #normalizeAndMigrateFacts(CaseOrganizeSnapshot)} */
    public static void normalizeFactsAndPending(CaseOrganizeSnapshot snap) {
        normalizeAndMigrateFacts(snap);
    }

    /** @deprecated 已合并进 {@link #normalizeAndMigrateFacts(CaseOrganizeSnapshot)} */
    static void migrateLegacyPendingFactLines(CaseOrganizeSnapshot snap) {
        normalizeAndMigrateFacts(snap);
    }

    /** 合同 Profile 的专属要件补充。 */
    public static void enrichContract(CaseOrganizeSnapshot snap) {
        List<String> missing = missingGroups(snap, CONTRACT_SEED_GROUPS);
        if (missing.size() >= 3) {
            String detail = String.join("、", missing);
            OrganizeOutputGuard.addGapOnce(snap, "合同履行要素", "缺少" + detail + "，违约责任与请求范围需结合补充材料判断。");
            log.warn("organize contract fact seeds thin cause={} missing={}", snap.getCauseOfAction(), missing);
        }
    }

    /** 侵权 Profile 的专属要件补充。 */
    public static void enrichTort(CaseOrganizeSnapshot snap) {
        List<String> missing = missingGroups(snap, TORT_SEED_GROUPS);
        if (missing.size() >= 2) {
            String detail = String.join("、", missing);
            OrganizeOutputGuard.addGapOnce(snap, "侵权构成要件", "缺少" + detail + "，责任认定与赔偿范围仅能作初步评估。");
            log.warn("organize tort fact seeds thin cause={} missing={}", snap.getCauseOfAction(), missing);
        }
    }

    private static void enrichMissingKeyElements(CaseOrganizeSnapshot snap) {
        String cause = snap.getCauseOfAction() == null ? "" : snap.getCauseOfAction();
        if (looksTortCause(cause)) {
            enrichTort(snap);
            return;
        }
        if (!looksContractCause(cause)) {
            return;
        }
        enrichContract(snap);
    }

    private static List<String> missingGroups(CaseOrganizeSnapshot snap, String[][] groups) {
        String joined = String.join(" ", snap.getFacts() == null ? List.of() : snap.getFacts()).toLowerCase(Locale.ROOT);
        List<String> missing = new ArrayList<>();
        for (String[] group : groups) {
            boolean hit = false;
            for (String m : group) {
                if (joined.contains(m.toLowerCase(Locale.ROOT))) {
                    hit = true;
                    break;
                }
            }
            if (!hit) {
                missing.add(group[0]);
            }
        }
        return missing;
    }

    private static boolean looksContractCause(String cause) {
        if (!StringUtils.hasText(cause)) {
            return false;
        }
        return cause.contains("合同") || cause.contains("买卖") || cause.contains("承揽") || cause.contains("服务");
    }

    private static boolean looksTortCause(String cause) {
        if (!StringUtils.hasText(cause)) {
            return false;
        }
        return cause.contains("侵权") || cause.contains("交通事故") || cause.contains("人身损害")
                || cause.contains("产品责任") || cause.contains("医疗损害") || cause.contains("环境污染")
                || cause.contains("动物") || cause.contains("安全保障") || cause.contains("网络侵权")
                || cause.contains("名誉权") || cause.contains("生命权") || cause.contains("健康权")
                || cause.contains("身体权");
    }
}
