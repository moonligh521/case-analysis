package com.moonligh.caseanalysis.infra.docparse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 第一批确定性法律字段检测：只标记候选和风险，不静默纠正原文。 */
public final class LegalFieldAnalyzer {
    private static final Pattern CASE_NO = Pattern.compile("[（(]\\d{4}[）)][^\\s，。]{1,24}号");
    private static final Pattern AMOUNT = Pattern.compile("(?:人民币)?\\s*[\u00a5¥]?[0-9][0-9,]*(?:\\.[0-9]{1,2})?\\s*(?:元|万元|亿元)");
    private static final Pattern DATE = Pattern.compile("(?:19|20)\\d{2}[年./-]\\d{1,2}[月./-]\\d{1,2}日?");
    private static final Pattern ID = Pattern.compile("(?<!\\d)\\d{17}[0-9Xx](?!\\d)");
    private LegalFieldAnalyzer() {}

    public static List<LegalFieldCandidate> analyze(List<RecognizedPage> pages) {
        List<LegalFieldCandidate> out = new ArrayList<>();
        if (pages == null) return out;
        for (RecognizedPage page : pages) {
            detect(out, page, CASE_NO, LegalFieldType.CASE_NUMBER);
            detect(out, page, AMOUNT, LegalFieldType.AMOUNT);
            detect(out, page, DATE, LegalFieldType.DATE);
            detect(out, page, ID, LegalFieldType.ID_CARD);
        }
        return List.copyOf(out);
    }

    private static void detect(List<LegalFieldCandidate> out, RecognizedPage page, Pattern pattern, LegalFieldType type) {
        String text = page.getMergedText(); if (text == null) return;
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group(); boolean valid = type != LegalFieldType.ID_CARD || validId(raw);
            double recognition = page.getOcrConfidence() == null ? 0.65 : page.getOcrConfidence();
            double validation = valid ? 0.9 : 0.25;
            OcrTextBlock block = findBlock(page.getBlocks(), raw);
            double provenance = block != null && block.getBbox() != null ? 1.0 : 0.45;
            double trusted = Math.max(0, Math.min(1, recognition * .45 + validation * .35 + provenance * .20));
            boolean review = !valid || trusted < .72 || type == LegalFieldType.AMOUNT;
            out.add(LegalFieldCandidate.builder().fieldId("fld_" + hash(page.getPageNo()+":"+type+":"+matcher.start()+":"+raw))
                    .type(type).rawValue(raw).normalizedValue(raw.replaceAll("\\s+", ""))
                    .pageNo(page.getPageNo()).bbox(block == null ? null : block.getBbox())
                    .blockId(block == null ? null : block.getBlockId()).engine(page.getOcrEngine())
                    .recognitionConfidence(recognition).validationConfidence(validation).provenanceConfidence(provenance)
                    .trustedConfidence(trusted).trustedStatus(review ? TrustedStatus.REVIEW_RECOMMENDED : TrustedStatus.VERIFIED_AUTO)
                    .validationStatus(valid ? ValidationStatus.VALID : ValidationStatus.SUSPICIOUS)
                    .evidence(List.of(ValidationEvidence.builder().ruleCode(type + "_FORMAT")
                            .passed(valid).message(valid ? "格式校验通过" : "格式校验失败").build()))
                    .requiresReview(review).build());
        }
    }

    private static OcrTextBlock findBlock(List<OcrTextBlock> blocks, String raw) {
        if (blocks == null) return null;
        return blocks.stream().filter(b -> b.getRawText() != null && b.getRawText().contains(raw)).findFirst().orElse(null);
    }
    private static boolean validId(String id) {
        if (id == null || id.length() != 18) return false;
        int[] w={7,9,10,5,8,4,2,1,6,3,7,9,10,5,8,4,2}; char[] c={'1','0','X','9','8','7','6','5','4','3','2'}; int sum=0;
        for(int i=0;i<17;i++){if(!Character.isDigit(id.charAt(i)))return false;sum+=(id.charAt(i)-'0')*w[i];}
        return Character.toUpperCase(id.charAt(17))==c[sum%11];
    }
    private static String hash(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(s.getBytes(StandardCharsets.UTF_8))).substring(0,16);}catch(Exception e){return Integer.toHexString(s.hashCode());}}
}
