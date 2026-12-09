package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.List;

public record SupportedMaterialFact(
        String factId,
        String candidateId,
        LegalFieldType fieldType,
        String normalizedValue,
        String quote,
        String attachmentId,
        String fileName,
        int pageNo,
        String blockId,
        String sourceLocator,
        String status,
        List<String> candidateIds) {}
