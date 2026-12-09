package com.moonligh.caseanalysis.service.caseanalysis.pipeline.result;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;

/**
 * 五成果之一：单个结果 Tab 处理器契约。
 * <p>实现类对应裁判预测 / 法律适用 / 法律意见 / 证据清单 / 延展分析。
 */
public interface ResultTabHandler {

    /** 本处理器对应的成果 Tab */
    CaseAnalysisResultTabEnum tab();

    /** 调用对应成果 Agent，写入 {@link CaseAnalysisContext#getResults()} */
    void handle(CaseAnalysisContext ctx);
}
