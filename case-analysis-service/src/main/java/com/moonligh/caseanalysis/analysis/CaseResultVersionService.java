package com.moonligh.caseanalysis.analysis;

import java.util.Optional;

/** 案情结果版本。只发布已完成 revision，供 draft 只读消费。 */
public interface CaseResultVersionService {

    void savePublished(PublishedCaseResult result);

    Optional<PublishedCaseResult> findPublished(String sessionId);

    int currentVersion(String sessionId);

    ResultVersion create(String sessionId, String factRevision);

    Optional<ResultVersion> findOpenCandidate(String sessionId, String factRevision);

    void markTabResult(String sessionId, int version, String tabCode, TabResult result);

    PublishDecision evaluate(String sessionId, int version);

    void publish(String sessionId, int version);

    Optional<ResultVersion> findPublishedVersion(String sessionId);

    Optional<ResultVersion> findVersion(String sessionId, int version);

    Optional<TabResult> tab(String sessionId, int version, String tabCode);

    void lockForRepair(String sessionId, int version);

    void unlockRepair(String sessionId);

    boolean isRepairing(String sessionId);
}
