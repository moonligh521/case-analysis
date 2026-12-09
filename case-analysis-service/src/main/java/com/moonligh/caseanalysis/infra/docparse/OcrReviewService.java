package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class OcrReviewService {
    private final OcrReviewTaskRepository repository;
    private final OcrProperties ocrProperties;

    public List<OcrReviewTask> list(String attachmentId) {
        return repository.list(attachmentId);
    }

    public List<OcrReviewTask> ensureAndList(String attachmentId, RecognitionResult recognition) {
        // 二读差异默认只留在识别诊断中；不创建前端待确认任务，也不打断上传流程。
        if (ocrProperties == null || !ocrProperties.isReviewTaskEnabled()) {
            return repository.list(attachmentId);
        }
        if (recognition != null) {
            if (recognition.getLegalFields() != null) for (LegalFieldCandidate f : recognition.getLegalFields()) if (f.isRequiresReview()) {
                repository.upsert(OcrReviewTask.builder().taskId("review_"+f.getFieldId())
                        .attachmentId(attachmentId).pageNo(f.getPageNo()).fieldId(f.getFieldId()).fieldType(f.getType())
                        .reason(f.getValidationStatus().name()).priority(priority(f)).status(OcrReviewStatus.PENDING)
                        .sourceText(f.getRawValue()).suggestedValue(f.getCorrectedValue()).bbox(f.getBbox())
                        .blockId(f.getBlockId()).createdAt(LocalDateTime.now()).build());
            }
            if (recognition.getConflicts() != null) for (OcrConflict c : recognition.getConflicts()) {
                if (!c.isRequiresReview()) continue;
                repository.upsert(OcrReviewTask.builder().taskId("review_" + c.getConflictId())
                        .attachmentId(attachmentId).pageNo(c.getPageNo()).reason(c.getConflictType())
                        .priority("P0").status(OcrReviewStatus.PENDING)
                        .sourceText(c.getNativeValue()==null?c.getPrimaryValue():c.getNativeValue())
                        .suggestedValue(c.getSecondaryValue()==null?c.getPrimaryValue():c.getSecondaryValue())
                        .bbox(c.getBbox()).createdAt(LocalDateTime.now()).build());
            }
            createCompletenessTasks(attachmentId, recognition);
        }
        return repository.list(attachmentId);
    }
    public void decide(String taskId,OcrReviewStatus status,String value,String reviewerId){
        if(status==null||status==OcrReviewStatus.PENDING)throw new IllegalArgumentException("请选择有效复核结论");
        repository.decide(taskId,status,value,reviewerId);
    }
    private static String priority(LegalFieldCandidate f){return f.getType()==LegalFieldType.AMOUNT||f.getType()==LegalFieldType.ID_CARD?"P0":"P1";}

    /**
     * 即使引擎未抽取出 legalFields，也不能让关键主体/号码截断静默通过。
     * 这些任务只要求律师核对原文，不擅自改写 OCR 内容。
     */
    private void createCompletenessTasks(String attachmentId, RecognitionResult recognition) {
        if (recognition.getUnreadablePages() != null) {
            for (Integer pageNo : recognition.getUnreadablePages()) {
                if (pageNo == null) continue;
                upsertHeuristic(attachmentId, pageNo, "UNREADABLE_PAGE", LegalFieldType.SEAL_TEXT, "P0",
                        "页面无可用识别文字", "请对照原件补录或强制重新识别");
            }
        }
        if (recognition.getPages() == null) return;
        for (RecognizedPage page : recognition.getPages()) {
            if (page == null) continue;
            String text = page.getMergedText();
            if (text == null || text.isBlank()) text = page.getOcrText();
            if (text == null || text.isBlank()) continue;
            String normalized = text.toLowerCase(Locale.ROOT);
            boolean masked = text.contains("……") || text.matches("(?s).*\\*{2,}.*") || text.matches("(?s).*\\.{3,}.*");
            boolean companyCut = text.matches("(?s).*(甲方|乙方|公司名称|验收单位|供货单位).{0,80}(某限公司|有限\\s*公司|股份有限\\s*$|公司\\s*$).*" );
            if (masked || companyCut) {
                upsertHeuristic(attachmentId, page.getPageNo(), "PARTY_OR_CONTACT_INCOMPLETE", LegalFieldType.PARTY_NAME, "P1",
                        "主体名称或联系方式存在遮挡、脱字或截断", excerpt(text));
            }
            if ((normalized.contains("统一社会信用代码") || normalized.contains("社会信用代码"))
                    && text.matches("(?s).*(统一社会信用代码|社会信用代码).{0,80}[^0-9A-Z\n][0-9A-Z ]{0,17}.*")) {
                upsertHeuristic(attachmentId, page.getPageNo(), "SOCIAL_CREDIT_CODE_INCOMPLETE", LegalFieldType.SOCIAL_CREDIT_CODE, "P0",
                        "统一社会信用代码疑似不完整", excerpt(text));
            }
        }
    }

    private void upsertHeuristic(String attachmentId, int pageNo, String reason, LegalFieldType type,
            String priority, String source, String suggested) {
        // task_id 列 VARCHAR(64)：不可拼接完整 attachmentId + 长 reason。
        repository.upsert(OcrReviewTask.builder().taskId(heuristicTaskId(attachmentId, pageNo, reason))
                .attachmentId(attachmentId).pageNo(pageNo).fieldId("heuristic_" + shortReason(reason)).fieldType(type)
                .reason(reason).priority(priority).status(OcrReviewStatus.PENDING).sourceText(source)
                .suggestedValue(suggested).createdAt(LocalDateTime.now()).build());
    }

    /** 稳定且 ≤64：rh_{attach12}_{page}_{reasonCode} */
    static String heuristicTaskId(String attachmentId, int pageNo, String reason) {
        String aid = attachmentId == null ? "x" : attachmentId;
        String shortAid = aid.length() <= 12 ? aid : aid.substring(0, 12);
        String id = "rh_" + shortAid + "_" + pageNo + "_" + shortReason(reason);
        return id.length() <= 64 ? id : id.substring(0, 64);
    }

    private static String shortReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "UNK";
        }
        return switch (reason) {
            case "PARTY_OR_CONTACT_INCOMPLETE" -> "PCI";
            case "SOCIAL_CREDIT_CODE_INCOMPLETE" -> "SCI";
            case "UNREADABLE_PAGE" -> "URP";
            default -> reason.length() <= 12 ? reason : reason.substring(0, 12);
        };
    }

    private static String excerpt(String text) {
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() <= 300 ? flat : flat.substring(0, 300) + "…";
    }
}
