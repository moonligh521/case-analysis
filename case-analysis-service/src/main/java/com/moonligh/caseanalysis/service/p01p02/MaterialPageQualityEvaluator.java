package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.PageQualityProfile;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** OCR 完成后的页质量评估：只生成风险和待办，不得阻断分析。 */
public class MaterialPageQualityEvaluator {

    public List<MaterialPageQuality> evaluate(String attachmentId, List<RecognizedPage> pages) {
        List<MaterialPageQuality> out = new ArrayList<>();
        if (pages == null || pages.isEmpty()) {
            return out;
        }
        Set<String> seenHash = new LinkedHashSet<>();
        Set<Integer> pageNos = new LinkedHashSet<>();
        boolean missingPage = hasPageGap(pages);
        for (RecognizedPage page : pages) {
            if (page == null) {
                continue;
            }
            pageNos.add(page.getPageNo());
            String text = textOf(page);
            String hash = hash(text);
            List<String> flags = new ArrayList<>();
            if (page.getQualityProfile() != null && page.getQualityProfile().getQualityFlags() != null) {
                flags.addAll(mapLegacyFlags(page.getQualityProfile()));
            }
            PageUsability usability = usabilityOf(page, text, flags);
            if (!hash.isBlank() && !seenHash.add(hash) && text.length() >= 12) {
                usability = PageUsability.DUPLICATE;
                addFlag(flags, "DUPLICATE");
            }
            if (missingPage) {
                addFlag(flags, "POSSIBLE_MISSING_PAGE");
            }
            double readability = readability(page, text, usability);
            String priority = reviewPriority(page, text, usability);
            out.add(MaterialPageQuality.of(
                    attachmentId,
                    page.getPageNo(),
                    usability,
                    readability,
                    page.getOcrConfidence(),
                    flags,
                    textBlockCount(page, text),
                    priority,
                    hash));
        }
        return out;
    }

    private static PageUsability usabilityOf(RecognizedPage page, String text, List<String> flags) {
        if (page.getStatus() == PageRecognizeStatus.UNREADABLE || page.getStatus() == PageRecognizeStatus.FAILED) {
            addFlag(flags, "UNREADABLE");
            return PageUsability.UNREADABLE;
        }
        if (text.isBlank() || text.trim().length() < 4) {
            addFlag(flags, "BLANK");
            return PageUsability.BLANK;
        }
        Double ocr = page.getOcrConfidence();
        PageQualityProfile profile = page.getQualityProfile();
        boolean blurry = flags.contains("BLURRY") || (profile != null && profile.getBlurScore() != null && profile.getBlurScore() < 80);
        if (blurry) {
            addFlag(flags, "BLURRY");
        }
        if ((ocr != null && ocr < 0.55) || blurry) {
            addFlag(flags, "LOW_QUALITY");
            return PageUsability.LOW_QUALITY;
        }
        return PageUsability.READABLE;
    }

    private static List<String> mapLegacyFlags(PageQualityProfile profile) {
        List<String> mapped = new ArrayList<>();
        for (String flag : profile.getQualityFlags()) {
            if (flag == null) {
                continue;
            }
            mapped.add(switch (flag) {
                case "BLUR" -> "BLURRY";
                case "LIKELY_BLANK" -> "BLANK";
                default -> flag;
            });
        }
        return mapped;
    }

    private static String reviewPriority(RecognizedPage page, String text, PageUsability usability) {
        if (usability == PageUsability.READABLE) {
            return "NONE";
        }
        boolean critical = containsAny(text, "元", "价款", "金额", "甲方", "乙方", "公司");
        boolean important = containsAny(text, "签章", "盖章", "付款", "验收", "支付");
        if (critical && (usability == PageUsability.LOW_QUALITY || usability == PageUsability.UNREADABLE)) {
            return "P0";
        }
        if (important || usability != PageUsability.READABLE) {
            return "P1";
        }
        return "P2";
    }

    private static double readability(RecognizedPage page, String text, PageUsability usability) {
        if (usability == PageUsability.UNREADABLE || usability == PageUsability.BLANK) {
            return 0.05;
        }
        double ocr = page.getOcrConfidence() == null ? 0.6 : page.getOcrConfidence();
        double length = Math.min(1.0, text.length() / 200.0);
        return Math.max(0, Math.min(1, ocr * 0.7 + length * 0.3));
    }

    private static int textBlockCount(RecognizedPage page, String text) {
        if (page.getBlocks() != null) {
            return (int) page.getBlocks().stream().filter(b -> b != null && b.getRawText() != null && !b.getRawText().isBlank()).count();
        }
        return text.isBlank() ? 0 : 1;
    }

    private static boolean hasPageGap(List<RecognizedPage> pages) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        Set<Integer> seen = new LinkedHashSet<>();
        for (RecognizedPage page : pages) {
            if (page == null) {
                continue;
            }
            seen.add(page.getPageNo());
            min = Math.min(min, page.getPageNo());
            max = Math.max(max, page.getPageNo());
        }
        if (seen.isEmpty() || max < min) {
            return false;
        }
        for (int i = min; i <= max; i++) {
            if (!seen.contains(i)) {
                return true;
            }
        }
        return false;
    }

    private static String textOf(RecognizedPage page) {
        if (page.getMergedText() != null && !page.getMergedText().isBlank()) {
            return page.getMergedText().trim();
        }
        return page.getOcrText() == null ? "" : page.getOcrText().trim();
    }

    private static boolean containsAny(String text, String... keys) {
        if (text == null) {
            return false;
        }
        for (String key : keys) {
            if (text.contains(key)) {
                return true;
            }
        }
        return false;
    }

    private static void addFlag(List<String> flags, String flag) {
        if (!flags.contains(flag)) {
            flags.add(flag);
        }
    }

    private static String hash(String text) {
        String normalized = text == null ? "" : text.replaceAll("\\s+", "");
        if (normalized.isBlank()) {
            return "";
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(normalized.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(normalized.hashCode());
        }
    }
}
