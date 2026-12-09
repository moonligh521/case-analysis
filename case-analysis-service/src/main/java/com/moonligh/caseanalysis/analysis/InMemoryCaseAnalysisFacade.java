package com.moonligh.caseanalysis.analysis;

import java.util.Optional;

/** 进程内案情门面。生产路径由 service 适配器接到现有编排器。 */
public final class InMemoryCaseAnalysisFacade implements CaseAnalysisFacade, CaseResultVersionService {

    private final CaseResultVersionService versions;

    public InMemoryCaseAnalysisFacade() {
        this(new InMemoryCaseResultVersionService());
    }

    public InMemoryCaseAnalysisFacade(CaseResultVersionService versions) {
        this.versions = versions == null ? new InMemoryCaseResultVersionService() : versions;
    }

    @Override
    public CaseTypeProfile resolveProfile(String causeOfAction) {
        return CaseTypeProfile.resolve(causeOfAction);
    }

    @Override
    public void publish(PublishedCaseResult result) {
        versions.savePublished(result);
    }

    @Override
    public Optional<PublishedCaseResult> publishedResult(String sessionId) {
        return versions.findPublished(sessionId);
    }

    @Override
    public void savePublished(PublishedCaseResult result) {
        publish(result);
    }

    @Override
    public Optional<PublishedCaseResult> findPublished(String sessionId) {
        return publishedResult(sessionId);
    }

    @Override
    public int currentVersion(String sessionId) {
        return versions.currentVersion(sessionId);
    }

    @Override
    public ResultVersion create(String sessionId, String factRevision) {
        return versions.create(sessionId, factRevision);
    }

    @Override
    public Optional<ResultVersion> findOpenCandidate(String sessionId, String factRevision) {
        return versions.findOpenCandidate(sessionId, factRevision);
    }

    @Override
    public void markTabResult(String sessionId, int version, String tabCode, TabResult result) {
        versions.markTabResult(sessionId, version, tabCode, result);
    }

    @Override
    public PublishDecision evaluate(String sessionId, int version) {
        return versions.evaluate(sessionId, version);
    }

    @Override
    public void publish(String sessionId, int version) {
        versions.publish(sessionId, version);
    }

    @Override
    public Optional<ResultVersion> findPublishedVersion(String sessionId) {
        return versions.findPublishedVersion(sessionId);
    }

    @Override
    public Optional<ResultVersion> findVersion(String sessionId, int version) {
        return versions.findVersion(sessionId, version);
    }

    @Override
    public Optional<TabResult> tab(String sessionId, int version, String tabCode) {
        return versions.tab(sessionId, version, tabCode);
    }

    @Override
    public void lockForRepair(String sessionId, int version) {
        versions.lockForRepair(sessionId, version);
    }

    @Override
    public void unlockRepair(String sessionId) {
        versions.unlockRepair(sessionId);
    }

    @Override
    public boolean isRepairing(String sessionId) {
        return versions.isRepairing(sessionId);
    }
}
