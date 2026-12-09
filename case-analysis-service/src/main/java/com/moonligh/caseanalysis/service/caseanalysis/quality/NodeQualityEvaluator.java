package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;

/** 单节点质量评估器。 */
public interface NodeQualityEvaluator {

    String nodeCode();

    NodeQualityReport evaluate(NodeQualityContext context);
}
