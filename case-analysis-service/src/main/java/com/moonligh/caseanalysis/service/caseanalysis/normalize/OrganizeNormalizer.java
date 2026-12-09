package com.moonligh.caseanalysis.service.caseanalysis.normalize;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSourceKind;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSourceTagger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * L2 梳理层整理：把用户确认的案情梳理拆成短要点、去重编号，供下游 LLM 投影使用。
 * 不修改用户可见的 organize 原文。
 */
@Component
public class OrganizeNormalizer {

    /** 事实要点条数上限，超出按时间序保留。 */
    public static final int MAX_FACTS = 24;

    /** 诉讼请求条数上限，超出按时间序保留。 */
    public static final int MAX_CLAIMS = 12;

    /** 超过该字数才按句号/分号拆成多条。 */
    public static final int SPLIT_OVER = 120;

    /** 用于抽取金额、日期等数字串，供冲突检测。 */
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    /** 超长事实按句号、中英文分号切开。 */
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[。；;]");

    /**
     * 将梳理快照整理为编号要点；空输入返回空对象。
     */
    public NormalizedOrganize normalize(CaseOrganizeSnapshot src) {
        /** 空快照无法整理，返回默认空结果以免调用方判空。 */
        if (src == null) {
            return new NormalizedOrganize();
        }
        /** 产出对象与用户可见 organize 分离。 */
        NormalizedOrganize out = new NormalizedOrganize();
        /** 复制当事人名单，避免共享可变列表。 */
        out.setPlaintiffs(copyNames(src.getPlaintiffs()));
        out.setDefendants(copyNames(src.getDefendants()));
        out.setThirdParties(copyNames(src.getThirdParties()));
        /** 案由正式名称映射到 causeName，编码与路径原样带出。 */
        out.setCauseName(src.getCauseOfAction());
        out.setCauseCode(src.getCauseCode());
        out.setCauseFullPath(src.getCauseFullPath());

        /** 先拆句再去重，保留更具体的一条。 */
        List<String> factPieces = expandFacts(src.getFacts());
        List<String> dedupedFacts = dedupeKeepLonger(factPieces);
        /** 请求只做规范化去重，不拆句。 */
        List<String> dedupedClaims = dedupeKeepLonger(copyNonBlank(src.getClaims()));

        /** 先在截断前识别数字冲突组，避免截断拆散冲突对。 */
        List<List<Integer>> conflictGroups = findNumberConflictGroups(dedupedFacts);
        /** 截断时优先成对保留冲突两腿，再按出现顺序留下其余要点。 */
        List<String> cappedFacts = capPreservingConflicts(dedupedFacts, conflictGroups, MAX_FACTS);
        List<String> cappedClaims = capSimple(dedupedClaims, MAX_CLAIMS);
        /** 被丢掉的条数计入 omittedCount。 */
        out.setOmittedCount(
                (dedupedFacts.size() - cappedFacts.size()) + (dedupedClaims.size() - cappedClaims.size()));

        /** 截断完成后再编号，保证 F01/C01 连续对应保留条目。 */
        List<FactBullet> factBullets = toFactBullets(cappedFacts);
        /** 仅对保留下来的要点打 conflict 标签并写 conflicts[]。 */
        markNumberConflicts(factBullets, out.getConflicts());
        appendRealPendingConflicts(src, out.getConflicts());
        out.setFactBullets(factBullets);
        out.setClaimBullets(toClaimBullets(cappedClaims));
        return out;
    }

    /**
     * 仅把真正的 CONFLICT 待核写入投影 conflicts。
     * 补证缺口 / AI 候选不得伪装成“存在两种说法”，否则会污染 P04 并诱发坏 JSON。
     */
    private static void appendRealPendingConflicts(CaseOrganizeSnapshot src, List<Map<String, Object>> conflicts) {
        if (src == null || conflicts == null) {
            return;
        }
        if (src.getPendingCheckItems() != null && !src.getPendingCheckItems().isEmpty()) {
            for (PendingCheck item : src.getPendingCheckItems()) {
                if (item == null || !"CONFLICT".equals(item.getKind()) || !StringUtils.hasText(item.getMessage())) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("topic", item.getMessage().trim());
                row.put("bulletIds", List.of());
                row.put("checkId", item.getCheckId());
                row.put("conflictField", item.getConflictField());
                conflicts.add(row);
            }
            return;
        }
        if (src.getPendingChecks() == null) {
            return;
        }
        for (String p : src.getPendingChecks()) {
            if (!StringUtils.hasText(p)) {
                continue;
            }
            String trimmed = p.trim();
            if (!(trimmed.contains("冲突") || trimmed.startsWith("[冲突待核]"))) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("topic", trimmed);
            row.put("bulletIds", List.of());
            conflicts.add(row);
        }
    }

    /**
     * 超长事实按句拆分；仍超长则按 SPLIT_OVER 硬切，保证每条 ≤120 字。
     * 续段继承首段溯源前缀（[用户陈述]/[材料:…]），不得改标为 AI 分析。
     */
    private List<String> expandFacts(List<String> facts) {
        List<String> pieces = new ArrayList<>();
        if (facts == null) {
            return pieces;
        }
        for (String fact : facts) {
            if (!StringUtils.hasText(fact)) {
                continue;
            }
            String trimmed = fact.trim();
            String provenancePrefix = provenancePrefix(trimmed);
            if (trimmed.length() <= SPLIT_OVER) {
                pieces.add(trimmed);
                continue;
            }
            String[] parts = SENTENCE_SPLIT.split(trimmed, -1);
            boolean any = false;
            boolean first = true;
            for (String part : parts) {
                if (!StringUtils.hasText(part)) {
                    continue;
                }
                any = true;
                String segment = part.trim();
                if (!first && StringUtils.hasText(provenancePrefix) && !segment.startsWith("[")) {
                    segment = provenancePrefix + segment;
                }
                first = false;
                chunkIfNeeded(segment, pieces, provenancePrefix);
            }
            if (!any) {
                chunkIfNeeded(trimmed, pieces, provenancePrefix);
            }
        }
        return pieces;
    }

    private static String provenancePrefix(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^((?:\\[用户陈述]|\\[材料:[^\\]]+])+\\s*)")
                .matcher(text);
        return m.find() ? m.group(1) : "";
    }

    /**
     * 单段仍超过上限时按字数切开，避免下游 bullet 过长；续块继续带溯源前缀。
     */
    private static void chunkIfNeeded(String text, List<String> pieces, String provenancePrefix) {
        String remain = text;
        boolean firstChunk = true;
        while (remain.length() > SPLIT_OVER) {
            String head = remain.substring(0, SPLIT_OVER);
            pieces.add(head);
            remain = remain.substring(SPLIT_OVER);
            firstChunk = false;
            if (StringUtils.hasText(provenancePrefix) && !remain.startsWith("[")) {
                remain = provenancePrefix + remain;
            }
        }
        if (StringUtils.hasText(remain)) {
            if (!firstChunk && StringUtils.hasText(provenancePrefix) && !remain.startsWith("[")) {
                remain = provenancePrefix + remain;
            }
            pieces.add(remain);
        }
    }

    /**
     * 规范化指纹完全相同则去重；A 包含 B 时保留更长的一条；数字冲突则双留。
     */
    private List<String> dedupeKeepLonger(List<String> pieces) {
        List<String> kept = new ArrayList<>();
        for (String piece : pieces) {
            String fp = fingerprint(piece);
            if (fp.isEmpty()) {
                continue;
            }
            boolean skip = false;
            for (int i = kept.size() - 1; i >= 0; i--) {
                String existing = kept.get(i);
                String kfp = fingerprint(existing);
                if (fp.equals(kfp)) {
                    skip = true;
                    break;
                }
                if (isNumberConflict(fp, kfp)) {
                    continue;
                }
                if (kfp.contains(fp) && kfp.length() >= fp.length()) {
                    skip = true;
                    break;
                }
                if (fp.contains(kfp) && fp.length() > kfp.length()) {
                    kept.remove(i);
                }
            }
            if (!skip) {
                kept.add(piece);
            }
        }
        return kept;
    }

    /**
     * 为事实分配 F01 起编号。
     */
    private static List<FactBullet> toFactBullets(List<String> texts) {
        List<FactBullet> bullets = new ArrayList<>();
        int seq = 1;
        for (String text : texts) {
            EvidenceSourceTagger.Tagged tagged = EvidenceSourceTagger.parse(text);
            FactBullet bullet = new FactBullet();
            bullet.setId(String.format("F%02d", seq++));
            bullet.setText(tagged.text());
            EvidenceSourceKind kind =
                    tagged.kind() == null ? EvidenceSourceKind.AI_ANALYSIS : tagged.kind();
            bullet.setSourceType(kind.codeString());
            bullets.add(bullet);
        }
        return bullets;
    }

    /**
     * 为请求分配 C01 起编号，并按文案启发式标注侧别。
     */
    private static List<ClaimBullet> toClaimBullets(List<String> texts) {
        List<ClaimBullet> bullets = new ArrayList<>();
        int seq = 1;
        for (String text : texts) {
            ClaimBullet bullet = new ClaimBullet();
            bullet.setId(String.format("C%02d", seq++));
            bullet.setText(text);
            bullet.setSide(guessClaimSide(text));
            bullets.add(bullet);
        }
        return bullets;
    }

    /**
     * 按出现顺序简单截断到上限。
     */
    private static List<String> capSimple(List<String> items, int max) {
        if (items.size() <= max) {
            return new ArrayList<>(items);
        }
        return new ArrayList<>(items.subList(0, max));
    }

    /**
     * 在截断前按主题骨架找出数字冲突组（下标列表）。
     */
    private List<List<Integer>> findNumberConflictGroups(List<String> facts) {
        Map<String, List<Integer>> byTopic = new LinkedHashMap<>();
        for (int i = 0; i < facts.size(); i++) {
            String fp = fingerprint(facts.get(i));
            String topic = stripDigits(fp);
            if (!StringUtils.hasText(topic) || extractNumbers(fp).isEmpty()) {
                continue;
            }
            byTopic.computeIfAbsent(topic, key -> new ArrayList<>()).add(i);
        }
        List<List<Integer>> groups = new ArrayList<>();
        for (List<Integer> indexes : byTopic.values()) {
            if (indexes.size() < 2) {
                continue;
            }
            List<List<String>> distinctNumbers = new ArrayList<>();
            for (int idx : indexes) {
                List<String> nums = extractNumbers(fingerprint(facts.get(idx)));
                if (!distinctNumbers.contains(nums)) {
                    distinctNumbers.add(nums);
                }
            }
            if (distinctNumbers.size() >= 2) {
                groups.add(indexes);
            }
        }
        return groups;
    }

    /**
     * 先按时间序取前 max 条；若冲突对只留下一腿，则挤掉最后一条非冲突事实以成对保留。
     * 若无法腾出位置，则丢掉该组已保留的腿，避免单边孤儿。
     */
    private static List<String> capPreservingConflicts(
            List<String> items, List<List<Integer>> conflictGroups, int max) {
        if (items.size() <= max) {
            return new ArrayList<>(items);
        }
        boolean[] keep = new boolean[items.size()];
        for (int i = 0; i < max; i++) {
            keep[i] = true;
        }
        Set<Integer> conflictMembers = new HashSet<>();
        for (List<Integer> group : conflictGroups) {
            conflictMembers.addAll(group);
        }
        for (List<Integer> group : conflictGroups) {
            List<Integer> missing = new ArrayList<>();
            int inCount = 0;
            for (int idx : group) {
                if (keep[idx]) {
                    inCount++;
                } else {
                    missing.add(idx);
                }
            }
            if (inCount == 0 || missing.isEmpty()) {
                continue;
            }
            for (int miss : missing) {
                int victim = findLastNonConflictKept(keep, conflictMembers);
                if (victim < 0) {
                    break;
                }
                keep[victim] = false;
                keep[miss] = true;
            }
        }
        for (List<Integer> group : conflictGroups) {
            int inCount = 0;
            int outCount = 0;
            for (int idx : group) {
                if (keep[idx]) {
                    inCount++;
                } else {
                    outCount++;
                }
            }
            if (inCount > 0 && outCount > 0) {
                for (int idx : group) {
                    keep[idx] = false;
                }
            }
        }
        List<String> capped = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            if (keep[i]) {
                capped.add(items.get(i));
            }
        }
        return capped;
    }

    /**
     * 从后往前找一条已保留且不属于任何冲突组的事实，作为腾位牺牲者。
     */
    private static int findLastNonConflictKept(boolean[] keep, Set<Integer> conflictMembers) {
        for (int i = keep.length - 1; i >= 0; i--) {
            if (keep[i] && !conflictMembers.contains(i)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 含「被告」→ defendant；含「第三人」→ third；其余视为原告侧。
     */
    static String guessClaimSide(String text) {
        if (text != null && text.contains("被告")) {
            return "defendant";
        }
        if (text != null && text.contains("第三人")) {
            return "third";
        }
        return "plaintiff";
    }

    /**
     * 去掉数字后主题相同、数字串不同：视为矛盾，双留并打 conflict 标签。
     */
    private static void markNumberConflicts(List<FactBullet> bullets, List<Map<String, Object>> conflicts) {
        Map<String, List<FactBullet>> byTopic = new LinkedHashMap<>();
        for (FactBullet bullet : bullets) {
            String fp = fingerprint(bullet.getText());
            String topic = stripDigits(fp);
            if (!StringUtils.hasText(topic) || extractNumbers(fp).isEmpty()) {
                continue;
            }
            byTopic.computeIfAbsent(topic, key -> new ArrayList<>()).add(bullet);
        }
        for (Map.Entry<String, List<FactBullet>> entry : byTopic.entrySet()) {
            List<FactBullet> group = entry.getValue();
            if (group.size() < 2) {
                continue;
            }
            List<List<String>> distinctNumbers = new ArrayList<>();
            for (FactBullet bullet : group) {
                List<String> nums = extractNumbers(fingerprint(bullet.getText()));
                if (!distinctNumbers.contains(nums)) {
                    distinctNumbers.add(nums);
                }
            }
            if (distinctNumbers.size() < 2) {
                continue;
            }
            List<String> ids = new ArrayList<>();
            for (FactBullet bullet : group) {
                if (!bullet.getTags().contains("conflict")) {
                    bullet.getTags().add("conflict");
                }
                ids.add(bullet.getId());
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("topic", group.get(0).getText().replaceAll("\\d+", "…"));
            row.put("bulletIds", ids);
            conflicts.add(row);
        }
    }

    /**
     * 主题骨架相同且数字集合不同，则不算包含去重，避免静默丢掉矛盾事实。
     */
    static boolean isNumberConflict(String fp1, String fp2) {
        String topic1 = stripDigits(fp1);
        String topic2 = stripDigits(fp2);
        if (!StringUtils.hasText(topic1) || !topic1.equals(topic2)) {
            return false;
        }
        return !extractNumbers(fp1).equals(extractNumbers(fp2));
    }

    /**
     * 规范化指纹：空白折叠、全角转半角、去标点、大小写归一，供精确/包含去重。
     */
    public static String fingerprint(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0xFF01 && c <= 0xFF5E) {
                c = (char) (c - 0xFEE0);
            }
            if (c == 0x3000 || Character.isWhitespace(c)) {
                continue;
            }
            c = Character.toLowerCase(c);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 去掉数字后得到主题骨架。 */
    private static String stripDigits(String fp) {
        if (fp == null) {
            return "";
        }
        return fp.replaceAll("\\d+", "");
    }

    /** 按出现顺序抽取连续数字串。 */
    private static List<String> extractNumbers(String fp) {
        List<String> nums = new ArrayList<>();
        if (fp == null) {
            return nums;
        }
        Matcher matcher = DIGITS.matcher(fp);
        while (matcher.find()) {
            nums.add(matcher.group());
        }
        return nums;
    }

    /** 复制非空名单并去掉首尾空白。 */
    private static List<String> copyNames(List<String> src) {
        return copyNonBlank(src);
    }

    /** 过滤空白字符串，返回新列表。 */
    private static List<String> copyNonBlank(List<String> src) {
        List<String> out = new ArrayList<>();
        if (src == null) {
            return out;
        }
        for (String item : src) {
            if (StringUtils.hasText(item)) {
                out.add(item.trim());
            }
        }
        return out;
    }
}
