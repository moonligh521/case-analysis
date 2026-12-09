package com.moonligh.caseanalysis.service.caseanalysis.quality;

/** P03 模型候选准入结果。normalizedText 仅内存使用，不得写入日志正文。 */
public record P03CandidateAdmission(
        Decision decision,
        String normalizedText,
        ContractEvidenceTopic topic,
        String targetCheckId,
        String reason) {

    public enum Decision {
        DROP,
        MERGE_DETERMINISTIC,
        ADMIT
    }

    public static P03CandidateAdmission drop(String text, String reason) {
        return new P03CandidateAdmission(Decision.DROP, text, null, null, reason);
    }

    public static P03CandidateAdmission drop(String text, ContractEvidenceTopic topic, String reason) {
        return new P03CandidateAdmission(Decision.DROP, text, topic, null, reason);
    }

    public static P03CandidateAdmission merge(String text, String checkId, String reason) {
        return new P03CandidateAdmission(
                Decision.MERGE_DETERMINISTIC, text, null, checkId, reason);
    }

    public static P03CandidateAdmission admit(String text, ContractEvidenceTopic topic, String reason) {
        return new P03CandidateAdmission(Decision.ADMIT, text, topic, null, reason);
    }
}
