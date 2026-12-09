package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldAnalyzer;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldCandidate;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 输出带来源锚点的字段候选；同字段多值全部保留。 */
public class MaterialFieldCandidateExtractor {

    private static final Pattern PARTY = Pattern.compile(
            "(甲\\s*方|乙\\s*方|验收单位|供货单位|买方|卖方)\\s*(?:[：:]|为)?\\s*"
                    + "([\\u4e00-\\u9fa5A-Za-z0-9（）()]{2,40}?(?:公司|厂|中心|部|院|所|店))");
    private static final Pattern CREDIT = Pattern.compile(
            "(?:统一社会信用代码|社会信用代码)\\s*[：:]?\\s*([0-9A-Z]{18})");
    private static final Pattern CONTRACT_NO = Pattern.compile(
            "(?:合同编号|合同号)\\s*[：:]?\\s*([A-Za-z0-9][A-Za-z0-9\\-_/]{2,31})");
    private static final Pattern PAYMENT_PHASE = Pattern.compile(
            "(第[一二三四五六七八九十\\d]+期|\\d+\\.\\d+)[^。；\\n]{0,40}(?:付款|支付)[^。；\\n]{0,80}");
    private static final Pattern ACCEPTANCE = Pattern.compile(
            "[^。；\\n]{0,20}(?:到货验收|终验|验收合格|验收结论)[^。；\\n]{0,80}");
    private static final Pattern INVOICE = Pattern.compile(
            "(?:发票号码|发票号)\\s*[：:]?\\s*([A-Za-z0-9]{4,32})");
    private static final Pattern DELIVERY = Pattern.compile(
            "(?:交付地点|交货地点)\\s*[：:]?\\s*([\\u4e00-\\u9fa5A-Za-z0-9]{2,40})");
    private static final Pattern WARRANTY = Pattern.compile("质保期[^。；\\n]{1,20}");
    private static final Pattern PAYMENT_FLOW = Pattern.compile(
            "(?:银行转账流水号|转账流水号|流水号)\\s*[：:]?\\s*([0-9]{8,32})");
    private static final Pattern DOCUMENT_TYPE = Pattern.compile(
            "(采购合同|销售合同|买卖合同|验收单|验收报告|增值税发票|对账单)");

    public List<MaterialFieldCandidate> extract(
            String caseId, String attachmentId, String fileName, List<RecognizedPage> pages) {
        List<MaterialFieldCandidate> out = new ArrayList<>();
        if (pages == null) {
            return out;
        }
        boolean anyReadable = false;
        boolean anyUnread = false;
        boolean sawAmount = false;
        boolean sawParty = false;
        for (RecognizedPage page : pages) {
            if (page == null) {
                continue;
            }
            boolean readable = page.getStatus() == PageRecognizeStatus.SUCCESS && hasText(page);
            if (readable) {
                anyReadable = true;
            } else if (page.getStatus() == PageRecognizeStatus.UNREADABLE
                    || page.getStatus() == PageRecognizeStatus.FAILED
                    || !hasText(page)) {
                anyUnread = true;
                MaterialFieldCandidate unread = new MaterialFieldCandidate();
                unread.setCandidateId(id(attachmentId, page.getPageNo(), "UNREAD", "page"));
                unread.setCaseId(caseId);
                unread.setAttachmentId(attachmentId);
                unread.setFileName(fileName);
                unread.setPageNo(page.getPageNo());
                unread.setFieldType(LegalFieldType.SEAL_TEXT);
                unread.setAbsenceReason(FieldAbsenceReason.NOT_READ);
                unread.setCandidateStatus(FieldCandidateStatus.PENDING_VERIFY);
                unread.setReviewPriority("P1");
                unread.setRiskTags(new ArrayList<>(List.of("OCR_PAGE_UNREADABLE")));
                unread.setConfidence(page.getOcrConfidence() == null ? 0.1 : page.getOcrConfidence());
                unread.setQuote("");
                out.add(unread);
                continue;
            }
            for (LegalFieldCandidate legal : LegalFieldAnalyzer.analyze(List.of(page))) {
                MaterialFieldCandidate mapped = fromLegal(caseId, attachmentId, fileName, page, legal);
                if (mapped.getFieldType() == LegalFieldType.AMOUNT) {
                    sawAmount = true;
                }
                if (mapped.getFieldType() == LegalFieldType.PARTY_NAME) {
                    sawParty = true;
                }
                out.add(mapped);
            }
            sawParty |= addMatches(out, caseId, attachmentId, fileName, page, PARTY, LegalFieldType.PARTY_NAME, 2);
            addMatches(out, caseId, attachmentId, fileName, page, CREDIT, LegalFieldType.SOCIAL_CREDIT_CODE, 1);
            addMatches(out, caseId, attachmentId, fileName, page, CONTRACT_NO, LegalFieldType.CONTRACT_NUMBER, 1);
            addMatches(out, caseId, attachmentId, fileName, page, PAYMENT_PHASE, LegalFieldType.PAYMENT_PHASE, 0);
            addMatches(out, caseId, attachmentId, fileName, page, ACCEPTANCE, LegalFieldType.ACCEPTANCE, 0);
            addMatches(out, caseId, attachmentId, fileName, page, INVOICE, LegalFieldType.INVOICE, 1);
            addMatches(out, caseId, attachmentId, fileName, page, DELIVERY, LegalFieldType.DELIVERY, 1);
            addMatches(out, caseId, attachmentId, fileName, page, WARRANTY, LegalFieldType.WARRANTY, 0);
            addMatches(out, caseId, attachmentId, fileName, page, PAYMENT_FLOW, LegalFieldType.PAYMENT_FLOW, 1);
            addMatches(out, caseId, attachmentId, fileName, page, DOCUMENT_TYPE, LegalFieldType.DOCUMENT_TYPE, 1);
        }
        if (anyReadable && !sawAmount) {
            out.add(absent(caseId, attachmentId, fileName, 1, LegalFieldType.AMOUNT, FieldAbsenceReason.NOT_WRITTEN));
        }
        if (anyUnread && !sawParty) {
            // 未读页已单独标记 NOT_READ；此处不把未写与未读混为一谈
        }
        return MaterialFieldCandidateRanker.rank(out);
    }

    private static MaterialFieldCandidate fromLegal(
            String caseId, String attachmentId, String fileName, RecognizedPage page, LegalFieldCandidate legal) {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(legal.getFieldId());
        c.setCaseId(caseId);
        c.setAttachmentId(attachmentId);
        c.setFileName(fileName);
        c.setPageNo(legal.getPageNo());
        c.setBlockId(legal.getBlockId());
        c.setFieldType(legal.getType());
        c.setRawValue(legal.getRawValue());
        c.setNormalizedValue(legal.getNormalizedValue());
        c.setAiOriginalValue(legal.getRawValue());
        c.setConfidence(legal.getTrustedConfidence() == null ? legal.getRecognitionConfidence() : legal.getTrustedConfidence());
        c.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
        c.setQuote(quote(page, legal.getRawValue()));
        c.setBbox(legal.getBbox());
        c.setReviewPriority(priority(legal.getType(), c.getConfidence()));
        List<String> tags = new ArrayList<>();
        if (legal.getType() == LegalFieldType.AMOUNT) {
            tags.add("OCR_AMOUNT_REVIEW");
        }
        if (legal.isRequiresReview()) {
            tags.add("REVIEW_REQUIRED");
        }
        c.setRiskTags(tags);
        return c;
    }

    private static boolean addMatches(
            List<MaterialFieldCandidate> out,
            String caseId,
            String attachmentId,
            String fileName,
            RecognizedPage page,
            Pattern pattern,
            LegalFieldType type,
            int valueGroup) {
        String text = textOf(page);
        Matcher matcher = pattern.matcher(text);
        boolean found = false;
        while (matcher.find()) {
            String captured = valueGroup > 0 && matcher.groupCount() >= valueGroup
                    ? matcher.group(valueGroup)
                    : matcher.group();
            if (captured == null || captured.isBlank()) {
                continue;
            }
            final String raw = captured.trim();
            if (out.stream().anyMatch(c -> c.getFieldType() == type && raw.equals(c.getNormalizedValue()))) {
                found = true;
                continue;
            }
            MaterialFieldCandidate c = new MaterialFieldCandidate();
            c.setCandidateId(id(attachmentId, page.getPageNo(), type.name(), raw));
            c.setCaseId(caseId);
            c.setAttachmentId(attachmentId);
            c.setFileName(fileName);
            c.setPageNo(page.getPageNo());
            c.setFieldType(type);
            c.setRawValue(raw);
            c.setNormalizedValue(raw.replaceAll("\\s+", ""));
            c.setAiOriginalValue(raw);
            double ocr = page.getOcrConfidence() == null ? 0.65 : page.getOcrConfidence();
            c.setConfidence(ocr);
            c.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
            c.setQuote(quote(page, raw));
            c.setReviewPriority(priority(type, ocr));
            if (type == LegalFieldType.PARTY_NAME && ocr < 0.85) {
                c.setRiskTags(new ArrayList<>(List.of("PARTY_NAME_AMBIGUOUS")));
            }
            out.add(c);
            found = true;
        }
        return found;
    }

    private static MaterialFieldCandidate absent(
            String caseId,
            String attachmentId,
            String fileName,
            int pageNo,
            LegalFieldType type,
            FieldAbsenceReason reason) {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(id(attachmentId, pageNo, type.name(), reason.name()));
        c.setCaseId(caseId);
        c.setAttachmentId(attachmentId);
        c.setFileName(fileName);
        c.setPageNo(pageNo);
        c.setFieldType(type);
        c.setAbsenceReason(reason);
        c.setCandidateStatus(FieldCandidateStatus.PENDING_VERIFY);
        c.setReviewPriority("P1");
        c.setConfidence(0.0);
        c.setRiskTags(new ArrayList<>(List.of(reason.name())));
        return c;
    }

    private static String priority(LegalFieldType type, Double confidence) {
        boolean critical = type == LegalFieldType.AMOUNT
                || type == LegalFieldType.PARTY_NAME
                || type == LegalFieldType.SOCIAL_CREDIT_CODE
                || type == LegalFieldType.ID_CARD;
        if (critical && (confidence == null || confidence < 0.85)) {
            return "P0";
        }
        if (critical || type == LegalFieldType.CONTRACT_NUMBER || type == LegalFieldType.DATE) {
            return "P1";
        }
        return "P2";
    }

    private static String quote(RecognizedPage page, String raw) {
        String text = textOf(page);
        if (raw == null || text.isBlank()) {
            return raw;
        }
        int idx = text.indexOf(raw);
        if (idx < 0) {
            return raw;
        }
        int from = Math.max(0, idx - 16);
        int to = Math.min(text.length(), idx + raw.length() + 16);
        return text.substring(from, to).replaceAll("\\s+", " ").trim();
    }

    private static boolean hasText(RecognizedPage page) {
        return !textOf(page).isBlank();
    }

    private static String textOf(RecognizedPage page) {
        if (page.getMergedText() != null && !page.getMergedText().isBlank()) {
            return page.getMergedText();
        }
        return page.getOcrText() == null ? "" : page.getOcrText();
    }

    private static String id(String attachmentId, int pageNo, String type, String raw) {
        String src = (attachmentId == null ? "" : attachmentId) + ":" + pageNo + ":" + type + ":" + raw;
        try {
            return "fld_" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(src.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception e) {
            return "fld_" + Integer.toHexString(src.hashCode());
        }
    }
}
