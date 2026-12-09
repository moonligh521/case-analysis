package com.moonligh.caseanalysis.analysis;

import java.util.List;

/** P02 材料总结。只消费已确认 P01 工件，不得触发 OCR。 */
public interface MaterialSummaryService {

    FactSummaryRevision summarize(String sessionId, List<String> attachmentIds);

    FactSummaryRevision getLatest(String sessionId);

    FactSummaryRevision rerun(String sessionId, List<String> attachmentIds, String reason);

    void invalidateAttachment(String sessionId, String attachmentId);
}
