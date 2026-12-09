package com.moonligh.caseanalysis.analysis;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialBlockView;
import com.moonligh.caseanalysis.material.MaterialPageView;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** 进程内 P02 总结。只读已确认材料页视图，重跑不调用 P01。 */
public final class InMemoryMaterialSummaryService implements MaterialSummaryService {

    private final MaterialArtifactQuery artifacts;
    private final ConcurrentHashMap<String, FactSummaryRevision> latest = new ConcurrentHashMap<>();
    private final AtomicInteger seq = new AtomicInteger();

    public InMemoryMaterialSummaryService(MaterialArtifactQuery artifacts) {
        this.artifacts = artifacts;
    }

    @Override
    public FactSummaryRevision summarize(String sessionId, List<String> attachmentIds) {
        return summarize(sessionId, attachmentIds, null);
    }

    @Override
    public FactSummaryRevision getLatest(String sessionId) {
        FactSummaryRevision current = latest.get(sessionId);
        if (current == null) {
            throw new LegalAiException("SUMMARY_NOT_FOUND", "no fact summary for " + sessionId);
        }
        return current;
    }

    @Override
    public FactSummaryRevision rerun(String sessionId, List<String> attachmentIds, String reason) {
        FactSummaryRevision parent = latest.get(sessionId);
        return summarize(sessionId, attachmentIds, parent == null ? null : parent.revision());
    }

    @Override
    public void invalidateAttachment(String sessionId, String attachmentId) {
        FactSummaryRevision current = latest.get(sessionId);
        if (current == null || attachmentId == null) {
            return;
        }
        List<ConfirmedFact> nextFacts = new ArrayList<>();
        boolean stale = false;
        for (ConfirmedFact fact : current.facts()) {
            boolean hit = fact.sources().stream().anyMatch(src -> attachmentId.equals(src.attachmentId()));
            if (hit) {
                nextFacts.add(fact.withStatus(ConfirmedFact.STALE));
                stale = true;
            } else {
                nextFacts.add(fact);
            }
        }
        latest.put(sessionId, new FactSummaryRevision(
                current.sessionId(),
                current.revision(),
                current.parentRevision(),
                stale ? FactSummaryRevision.STALE : current.status(),
                current.inputOcrRevisions(),
                nextFacts));
    }

    private FactSummaryRevision summarize(String sessionId, List<String> attachmentIds, String parentRevision) {
        List<ConfirmedFact> facts = new ArrayList<>();
        LinkedHashSet<String> ocrRevisions = new LinkedHashSet<>();
        if (attachmentIds != null) {
            for (String attachmentId : attachmentIds) {
                MaterialArtifact artifact = artifacts == null ? null : artifacts.findLatest(attachmentId).orElse(null);
                if (artifact == null || !artifact.confirmed()) {
                    continue;
                }
                ocrRevisions.add(artifact.artifactRevision());
                facts.addAll(factsFrom(artifact));
            }
        }
        String revision = "fact-v" + seq.incrementAndGet();
        FactSummaryRevision created = new FactSummaryRevision(
                sessionId,
                revision,
                parentRevision,
                FactSummaryRevision.CURRENT,
                List.copyOf(ocrRevisions),
                facts);
        latest.put(sessionId, created);
        return created;
    }

    private static List<ConfirmedFact> factsFrom(MaterialArtifact artifact) {
        List<ConfirmedFact> facts = new ArrayList<>();
        for (MaterialPageView page : artifact.pages()) {
            if (page.blocks() != null && !page.blocks().isEmpty()) {
                for (MaterialBlockView block : page.blocks()) {
                    String sourceId = artifact.attachmentId() + ":" + block.blockId();
                    facts.add(new ConfirmedFact(
                            "fact:" + sourceId,
                            block.text(),
                            ConfirmedFact.CONFIRMED,
                            List.of(new FactSourceAnchor(
                                    sourceId,
                                    artifact.attachmentId(),
                                    page.pageNo(),
                                    block.blockId(),
                                    artifact.artifactRevision()))));
                }
            } else if (page.pageNo() > 0) {
                String sourceId = artifact.attachmentId() + ":p." + page.pageNo();
                facts.add(new ConfirmedFact(
                        "fact:" + sourceId,
                        page.text(),
                        ConfirmedFact.CONFIRMED,
                        List.of(new FactSourceAnchor(
                                sourceId,
                                artifact.attachmentId(),
                                page.pageNo(),
                                "p." + page.pageNo(),
                                artifact.artifactRevision()))));
            }
        }
        return facts;
    }
}
