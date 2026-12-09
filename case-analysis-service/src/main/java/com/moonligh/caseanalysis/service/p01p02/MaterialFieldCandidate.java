package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.BoundingBox;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class MaterialFieldCandidate {
    private String candidateId;
    private String caseId;
    private String attachmentId;
    private String fileName;
    private int pageNo;
    private String blockId;
    private LegalFieldType fieldType;
    private String rawValue;

    /** 领域侧只消费类型码字符串，避免 analysis 依赖 docparse 枚举。 */
    public String getFieldTypeCode() {
        return fieldType == null ? null : fieldType.name();
    }

    public void setFieldTypeCode(String fieldTypeCode) {
        if (fieldTypeCode == null || fieldTypeCode.isBlank()) {
            this.fieldType = null;
            return;
        }
        this.fieldType = LegalFieldType.valueOf(fieldTypeCode.trim());
    }
    private String normalizedValue;
    private Double confidence;
    private FieldCandidateStatus candidateStatus = FieldCandidateStatus.CANDIDATE;
    private String quote;
    private BoundingBox bbox;
    private List<String> riskTags = new ArrayList<>();
    private int version = 1;
    private String reviewPriority = "NONE";
    private FieldAbsenceReason absenceReason;
    private String aiOriginalValue;

    public MaterialFieldCandidate copy() {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.candidateId = candidateId;
        c.caseId = caseId;
        c.attachmentId = attachmentId;
        c.fileName = fileName;
        c.pageNo = pageNo;
        c.blockId = blockId;
        c.fieldType = fieldType;
        c.rawValue = rawValue;
        c.normalizedValue = normalizedValue;
        c.confidence = confidence;
        c.candidateStatus = candidateStatus;
        c.quote = quote;
        c.bbox = bbox;
        c.riskTags = riskTags == null ? new ArrayList<>() : new ArrayList<>(riskTags);
        c.version = version;
        c.reviewPriority = reviewPriority;
        c.absenceReason = absenceReason;
        c.aiOriginalValue = aiOriginalValue;
        return c;
    }
}
