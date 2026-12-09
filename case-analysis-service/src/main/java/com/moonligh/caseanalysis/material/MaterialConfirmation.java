package com.moonligh.caseanalysis.material;

import java.time.Instant;

/**
 * 人工确认。独立于 OCR revision 保存；重新确认只增加 confirmationRevision。
 */
public record MaterialConfirmation(
        String confirmedText,
        String reviewerId,
        String confirmationRevision,
        Instant confirmedAt) {

    public static MaterialConfirmation of(String confirmedText, String reviewerId, String confirmationRevision) {
        return new MaterialConfirmation(confirmedText, reviewerId, confirmationRevision, Instant.now());
    }
}
