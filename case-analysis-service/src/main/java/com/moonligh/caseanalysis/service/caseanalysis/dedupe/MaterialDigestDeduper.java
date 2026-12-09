package com.moonligh.caseanalysis.service.caseanalysis.dedupe;

import com.moonligh.caseanalysis.service.caseanalysis.normalize.OrganizeNormalizer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * L1 材料层 digest 轻量去重：sha256 精确键 + 近重复（共享前缀且长度比≥0.9 保留更长）。
 * <p>去重对象是入模摘录文本，不删除用户附件。
 */
@Component
public class MaterialDigestDeduper {

    private static final Logger log = LoggerFactory.getLogger(MaterialDigestDeduper.class);

    /** 近重复判定：较短/较长指纹长度比下限。 */
    private static final double NEAR_DUP_MIN_LENGTH_RATIO = 0.9;

    /** 千分位逗号：1,452,803 → 1452803，便于金额变体归一。 */
    private static final Pattern THOUSAND_COMMA = Pattern.compile("(?<=\\d),(?=\\d)");

    /** 抽取连续数字串，供金额冲突检测。 */
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    /** 最近一次 dedupe 丢弃条数，供单测与调用方观测。 */
    private int lastDroppedCount;

    /**
     * 对纯 digest 字符串列表去重；自动分配 D01… 序号作为 id。
     */
    public List<String> dedupeDigests(List<String> digests) {
        if (digests == null || digests.isEmpty()) {
            lastDroppedCount = 0;
            return List.of();
        }
        List<MaterialDigestItem> items = new ArrayList<>();
        int seq = 1;
        for (String digest : digests) {
            items.add(new MaterialDigestItem(String.format("D%02d", seq++), digest));
        }
        List<MaterialDigestItem> kept = dedupeItems(items);
        List<String> out = new ArrayList<>(kept.size());
        for (MaterialDigestItem item : kept) {
            out.add(item.getText());
        }
        return out;
    }

    /**
     * 对带 id 的材料条目去重，返回过滤后列表并记录 droppedDuplicates。
     */
    public List<MaterialDigestItem> dedupeItems(List<MaterialDigestItem> items) {
        lastDroppedCount = 0;
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<MaterialDigestItem> kept = new ArrayList<>();
        for (MaterialDigestItem item : items) {
            if (item == null || !StringUtils.hasText(item.getText())) {
                continue;
            }
            MaterialDigestItem normalized = new MaterialDigestItem(item.getId(), item.getText().trim());
            String fp = fingerprint(normalized.getText());
            if (!StringUtils.hasText(fp)) {
                continue;
            }
            String key = sha256Hex(fp);
            boolean skip = false;
            for (int i = kept.size() - 1; i >= 0; i--) {
                MaterialDigestItem existing = kept.get(i);
                String efp = fingerprint(existing.getText());
                String ekey = sha256Hex(efp);
                if (key.equals(ekey)) {
                    skip = true;
                    lastDroppedCount++;
                    logDropped(existing.getId(), normalized.getId(), "exact");
                    break;
                }
                if (isNumberConflict(fp, efp)) {
                    continue;
                }
                if (isNearDuplicate(fp, efp)) {
                    if (normalized.getText().length() > existing.getText().length()) {
                        kept.remove(i);
                        lastDroppedCount++;
                        logDropped(existing.getId(), normalized.getId(), "near-longer");
                    } else {
                        skip = true;
                        lastDroppedCount++;
                        logDropped(normalized.getId(), existing.getId(), "near-shorter");
                    }
                    break;
                }
            }
            if (!skip) {
                kept.add(normalized);
            }
        }
        if (lastDroppedCount > 0) {
            log.info("material digest dedupe droppedDuplicates={} kept={}", lastDroppedCount, kept.size());
        }
        return kept;
    }

    /** 返回最近一次 dedupe 丢弃条数。 */
    public int getLastDroppedCount() {
        return lastDroppedCount;
    }

    /**
     * 单测用：暴露规范化指纹，便于构造近重复样例。
     */
    String fingerprintForTest(String text) {
        return fingerprint(text);
    }

    /**
     * 规范化指纹：去千分位逗号后复用 OrganizeNormalizer 指纹规则。
     */
    static String fingerprint(String text) {
        if (text == null) {
            return "";
        }
        String withoutCommas = THOUSAND_COMMA.matcher(text).replaceAll("");
        return OrganizeNormalizer.fingerprint(withoutCommas);
    }

    /**
     * 较短指纹是较长指纹前缀，且长度比≥阈值，视为近重复。
     */
    static boolean isNearDuplicate(String fp1, String fp2) {
        if (!StringUtils.hasText(fp1) || !StringUtils.hasText(fp2)) {
            return false;
        }
        int minLen = Math.min(fp1.length(), fp2.length());
        int maxLen = Math.max(fp1.length(), fp2.length());
        if (maxLen == 0 || (double) minLen / maxLen < NEAR_DUP_MIN_LENGTH_RATIO) {
            return false;
        }
        String shorter = fp1.length() <= fp2.length() ? fp1 : fp2;
        String longer = fp1.length() > fp2.length() ? fp1 : fp2;
        return longer.startsWith(shorter);
    }

    /**
     * 主题骨架相同且数字集合不同：视为矛盾，两条都保留。
     */
    static boolean isNumberConflict(String fp1, String fp2) {
        String topic1 = stripDigits(fp1);
        String topic2 = stripDigits(fp2);
        if (!StringUtils.hasText(topic1) || !topic1.equals(topic2)) {
            return false;
        }
        return !extractNumbers(fp1).equals(extractNumbers(fp2));
    }

    /** 去掉数字后得到主题骨架。 */
    private static String stripDigits(String fp) {
        return fp == null ? "" : fp.replaceAll("\\d+", "");
    }

    /** 按出现顺序抽取连续数字串。 */
    private static List<String> extractNumbers(String fp) {
        List<String> nums = new ArrayList<>();
        if (fp == null) {
            return nums;
        }
        var matcher = DIGITS.matcher(fp);
        while (matcher.find()) {
            nums.add(matcher.group());
        }
        return nums;
    }

    /** sha256 十六进制摘要，作为精确去重键。 */
    static String sha256Hex(String normalized) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = normalized == null ? new byte[0] : normalized.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (Exception e) {
            return "";
        }
    }

    /** 记录被丢弃条目及原因，便于排查重复材料。 */
    private void logDropped(String droppedId, String keptId, String reason) {
        log.debug("material digest dedupe drop droppedId={} keptId={} reason={}", droppedId, keptId, reason);
    }
}
