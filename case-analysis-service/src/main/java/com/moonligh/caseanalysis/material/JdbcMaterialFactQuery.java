package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class JdbcMaterialFactQuery implements MaterialFactQuery {

    private final LargeMaterialRuntimeRepository runtime;
    private final JdbcCaseMaterialFactSetStore caseFactSets;

    public JdbcMaterialFactQuery(LargeMaterialRuntimeRepository runtime, JdbcCaseMaterialFactSetStore caseFactSets) {
        this.runtime = runtime;
        this.caseFactSets = caseFactSets;
    }

    @Override
    public String coverageStatus(String attachmentId, String materialVersion) {
        return runtime.coverageStatus(attachmentId, materialVersion);
    }

    @Override
    public List<MaterialAtomicFact> findFactsByIds(List<String> factIds, int limit) {
        return runtime.findFactsByIds(factIds, limit).stream()
                .map(fact -> new MaterialAtomicFact(
                        fact.factId(),
                        fact.factType(),
                        fact.factKey(),
                        fact.pageFrom(),
                        fact.pageTo(),
                        fact.quoteText(),
                        fact.confidence()))
                .toList();
    }

    @Override
    public List<String> findFactIdsForAttachments(List<String> attachmentIds, int limit) {
        return runtime.findFactIdsForAttachments(attachmentIds, limit);
    }

    @Override
    public CaseMaterialFactSet rebuildCaseFactSet(String sessionId, List<MaterialAttachmentRef> attachments,
            String analysisFocus) {
        List<JdbcCaseMaterialFactSetStore.SourceFact> facts = new ArrayList<>();
        for (MaterialAttachmentRef ref : attachments == null ? List.<MaterialAttachmentRef>of() : attachments) {
            if (ref == null || ref.attachmentId() == null || ref.materialVersion() == null) continue;
            for (LargeMaterialRuntimeRepository.AtomicFact fact : runtime.findFacts(ref.attachmentId(), ref.materialVersion())) {
                facts.add(new JdbcCaseMaterialFactSetStore.SourceFact(ref.attachmentId(), ref.materialVersion(),
                        ref.fileName(), fact.factId(), fact.factType(), payloadMap(fact.payload()), fact.pageFrom(), fact.pageTo(),
                        fact.quoteText(), fact.confidence()));
            }
        }
        return caseFactSets.rebuild(sessionId, attachments, analysisFocus, facts);
    }

    @Override
    public CaseMaterialFactSet findLatestCaseFactSet(String sessionId) {
        return caseFactSets.findLatest(sessionId);
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, Object> payloadMap(Object payload) {
        return payload instanceof java.util.Map<?, ?> map
                ? (java.util.Map<String, Object>) map
                : java.util.Map.of("quote", payload == null ? "" : String.valueOf(payload));
    }
}
