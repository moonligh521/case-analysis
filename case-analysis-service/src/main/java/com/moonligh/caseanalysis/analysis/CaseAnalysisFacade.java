package com.moonligh.caseanalysis.analysis;

import java.util.Optional;

/** 案情分析门面：Profile 路由与已发布成果读取。P02–P11 实现仍由 service 适配。 */
public interface CaseAnalysisFacade {

    CaseTypeProfile resolveProfile(String causeOfAction);

    void publish(PublishedCaseResult result);

    Optional<PublishedCaseResult> publishedResult(String sessionId);

    int currentVersion(String sessionId);
}
