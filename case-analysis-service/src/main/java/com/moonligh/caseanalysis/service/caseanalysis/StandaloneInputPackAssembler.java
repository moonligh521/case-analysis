package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.material.MaterialPageQualityView;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.service.caseanalysis.quality.AttachmentDigestBuilder;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 从 Material SPI 和会话用户输入构造不可变 P03 输入。 */
@Component
public class StandaloneInputPackAssembler {

    private final MaterialArtifactQuery artifactQuery;
    private final MaterialFactQuery factQuery;
    private final Clock clock;
    private final P03InputViewFactory inputViewFactory;

    public StandaloneInputPackAssembler(MaterialArtifactQuery artifactQuery, MaterialFactQuery factQuery) {
        this(artifactQuery, factQuery, Clock.systemUTC(), new P03InputViewFactory(new com.fasterxml.jackson.databind.ObjectMapper()));
    }

    public StandaloneInputPackAssembler(
            MaterialArtifactQuery artifactQuery, MaterialFactQuery factQuery, Clock clock) {
        this(artifactQuery, factQuery, clock, new P03InputViewFactory(new com.fasterxml.jackson.databind.ObjectMapper()));
    }

    @org.springframework.beans.factory.annotation.Autowired
    public StandaloneInputPackAssembler(
            MaterialArtifactQuery artifactQuery,
            MaterialFactQuery factQuery,
            Clock clock,
            P03InputViewFactory inputViewFactory) {
        this.artifactQuery = java.util.Objects.requireNonNull(artifactQuery, "artifactQuery");
        this.factQuery = java.util.Objects.requireNonNull(factQuery, "factQuery");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.inputViewFactory = java.util.Objects.requireNonNull(inputViewFactory, "inputViewFactory");
    }

    public StandaloneInputPack assemble(CaseAnalysisSessionDocument doc) {
        if (doc == null || !StringUtils.hasText(doc.getSessionId())) {
            throw new IllegalArgumentException("会话不能为空");
        }
        List<MaterialArtifactEntry> artifacts = new ArrayList<>();
        LinkedHashSet<String> unreadable = new LinkedHashSet<>();
        LinkedHashSet<String> includedAttachmentIds = new LinkedHashSet<>();
        for (String attachmentId : safe(doc.getAttachmentIds())) {
            if (!StringUtils.hasText(attachmentId)) {
                continue;
            }
            var selection = java.util.Objects.requireNonNull(
                    artifactQuery.selection(attachmentId.trim()),
                    "artifactQuery.selection(" + attachmentId.trim() + ")");
            MaterialArtifact artifact = artifactQuery.findLatest(attachmentId.trim()).orElse(null);
            if (artifact == null) {
                artifacts.add(MaterialArtifactEntry.fromSelection(
                        attachmentId.trim(), null, null, false, "", List.of(), "", selection));
                if (!selection.excluded()) {
                    includedAttachmentIds.add(attachmentId.trim());
                    unreadable.add("附件 " + attachmentId.trim() + " 尚无 P01 工件");
                }
                continue;
            }
            artifacts.add(MaterialArtifactEntry.fromSelection(
                    artifact.attachmentId(),
                    artifact.artifactRevision(),
                    artifact.confirmationRevision(),
                    artifact.confirmed(),
                    artifact.confirmedText(),
                    artifact.pageQualities(),
                    artifact.fileName(),
                    selection));
            if (selection.excluded()) {
                continue;
            }
            includedAttachmentIds.add(artifact.attachmentId());
            for (MaterialPageQualityView quality : artifact.pageQualities()) {
                if (quality != null && isUnreadable(quality)) {
                    unreadable.add(artifact.attachmentId() + ":p." + quality.pageNo() + " 无可读文本");
                }
            }
        }

        CaseMaterialFactSet set = factQuery.findLatestCaseFactSet(doc.getSessionId());
        List<CaseMaterialFactSet.CaseMaterialFact> facts =
                set == null || set.facts() == null
                        ? List.of()
                        : set.facts().stream()
                                .map(fact -> retainIncludedEvidence(fact, includedAttachmentIds))
                                .filter(java.util.Objects::nonNull)
                                .toList();
        List<CaseMaterialFactSet.CaseMaterialConflict> conflicts =
                set == null || set.conflicts() == null ? List.of() : set.conflicts();
        artifacts = compactConfirmedDigests(artifacts);
        if (set != null) {
            unreadable.addAll(safe(set.missingThemes()));
            unreadable.addAll(safe(set.warnings()));
        }

        List<SourceRef> refs = new ArrayList<>();
        for (CaseMaterialFactSet.CaseMaterialFact fact : facts) {
            if (fact == null || fact.evidenceRefs() == null) {
                continue;
            }
            for (CaseMaterialFactSet.EvidenceRef ref : fact.evidenceRefs()) {
                if (ref != null) {
                    refs.add(new SourceRef(
                            ref.attachmentId(), ref.fileName(), ref.pageFrom(), ref.pageTo(),
                            ref.factId(), ref.quote(), ref.confidence()));
                }
            }
        }
        var sync = doc.getSync();
        return new StandaloneInputPack(
                doc.getSessionId(),
                String.valueOf(doc.getInputRevision() == null ? 0L : doc.getInputRevision()),
                Instant.now(clock),
                sync == null ? "" : sync.getSummary(),
                sync == null ? "" : sync.getAnalysisFocus(),
                sync == null ? "" : sync.getOurRole(),
                sync == null ? "" : sync.getGoal(),
                set == null ? "NOT_CREATED" : set.readiness(),
                artifacts,
                facts,
                conflicts,
                set == null ? List.of() : safe(set.missingThemes()),
                set == null ? List.of() : safe(set.warnings()),
                new ArrayList<>(unreadable),
                refs,
                sync == null ? "" : sync.getCourt(),
                sync == null ? "" : sync.getJudge());
    }

    public com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot project(
            StandaloneInputPack pack) {
        return inputViewFactory.create(pack);
    }

    private static boolean isUnreadable(MaterialPageQualityView quality) {
        return quality.text().isBlank()
                || "FAILED".equalsIgnoreCase(quality.status())
                || "UNREADABLE".equalsIgnoreCase(quality.status());
    }

    private static CaseMaterialFactSet.CaseMaterialFact retainIncludedEvidence(
            CaseMaterialFactSet.CaseMaterialFact fact, java.util.Set<String> includedIds) {
        if (fact == null || fact.evidenceRefs() == null) return null;
        if (fact.evidenceRefs().isEmpty()) {
            return includedIds.isEmpty() ? null : fact;
        }
        var evidence = fact.evidenceRefs().stream()
                .filter(java.util.Objects::nonNull)
                .filter(ref -> includedIds.contains(ref.attachmentId()))
                .toList();
        return evidence.isEmpty()
                ? null
                : new CaseMaterialFactSet.CaseMaterialFact(
                        fact.caseFactId(), fact.type(), fact.normalizedKey(), fact.payload(), evidence);
    }

    private static List<MaterialArtifactEntry> compactConfirmedDigests(
            List<MaterialArtifactEntry> artifacts) {
        List<MaterialArtifactEntry> withText = artifacts.stream()
                .filter(entry -> entry != null && !entry.excluded() && StringUtils.hasText(entry.confirmedText()))
                .toList();
        SyncRunReq req = new SyncRunReq();
        req.setAttachmentPacks(withText.stream().map(entry -> {
            AttachmentSyncPack pack = new AttachmentSyncPack();
            pack.setAttachmentId(entry.attachmentId());
            pack.setFileName(StringUtils.hasText(entry.fileName()) ? entry.fileName() : entry.attachmentId());
            pack.setBody(entry.confirmedText());
            pack.setSource("CONFIRMED_EXCERPT");
            return pack;
        }).toList());
        List<String> digests = AttachmentDigestBuilder.build(req);
        java.util.Map<String, String> byAttachment = new java.util.LinkedHashMap<>();
        for (int i = 0; i < withText.size() && i < digests.size(); i++) {
            byAttachment.put(withText.get(i).attachmentId(), digests.get(i));
        }
        return artifacts.stream().map(entry -> {
            String digest = byAttachment.get(entry.attachmentId());
            if (digest == null && (!entry.confirmed() || entry.excluded() || !StringUtils.hasText(entry.confirmedText()))) {
                return entry;
            }
            return new MaterialArtifactEntry(
                    entry.attachmentId(), entry.artifactRevision(), entry.confirmationRevision(),
                    entry.confirmed(), entry.relevance(), entry.excluded(),
                    digest == null ? "" : digest, entry.pageQualities(), entry.fileName());
        }).toList();
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }
}
