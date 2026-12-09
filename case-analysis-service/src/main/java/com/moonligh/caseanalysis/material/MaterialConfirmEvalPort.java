package com.moonligh.caseanalysis.material;

/**
 * 附件确认/整理旁路评测。实现放 analysis，由 start 装配；material 不得依赖 analysis。
 */
public interface MaterialConfirmEvalPort {

    void reportComplete(
            String sessionId,
            String attachmentId,
            String fileName,
            String reviewerId,
            String organizeVersion);

    void reportFailed(
            String sessionId,
            String attachmentId,
            String fileName,
            String reviewerId,
            String error);
}
