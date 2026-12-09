package com.moonligh.caseanalysis.service.p01p02;

import java.time.Instant;

public record MaterialConfirmationAudit(
        String auditId,
        String attachmentId,
        String materialVersion,
        String candidateId,
        String operatorId,
        Instant operatedAt,
        String action,
        String originalValue,
        String correctedValue,
        String reason,
        int version) {}
