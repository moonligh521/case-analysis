package com.moonligh.caseanalysis.service.citation;

import com.moonligh.caseanalysis.domain.citation.CitationCheckResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;

/**
 * 成文后法条引用核验：未通过则净化正文。
 */
public interface CitationValidator {

    /**
     * @param content      模型生成正文
     * @param statuteRefs  本轮 RAG 法条（优先匹配）
     * @return 含校验明细与（可能净化后的）正文
     */
    CitationCheckResult validateAndPurify(String content, List<DocumentPanelItem> statuteRefs);
}
