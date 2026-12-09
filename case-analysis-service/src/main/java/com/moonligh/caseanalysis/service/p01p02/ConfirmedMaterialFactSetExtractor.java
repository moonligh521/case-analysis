package com.moonligh.caseanalysis.service.p01p02;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.docparse.LargeMaterialFactMapper;
import com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic P02 boundary for confirmed material. It invokes the same production page-fact
 * mapper used by confirmed attachment processing and assembles its canonical material fact set.
 */
public final class ConfirmedMaterialFactSetExtractor {
    private final ObjectMapper objectMapper;
    private final LargeMaterialFactMapper factMapper;

    public ConfirmedMaterialFactSetExtractor() {
        this.objectMapper = new ObjectMapper();
        this.factMapper = new LargeMaterialFactMapper(objectMapper);
    }

    public CaseMaterialFactSet extract(
            String sessionId, String analysisFocus, List<ConfirmedMaterial> materials) {
        List<CaseMaterialFactSet.CaseMaterialFact> facts = new ArrayList<>();
        LinkedHashSet<String> themes = new LinkedHashSet<>();
        for (ConfirmedMaterial material : materials) {
            List<MaterialFieldCandidate> candidates = new P02MaterialFieldExtractionService()
                    .extractConfirmed(sessionId, material.materialId(), material.fileName(), material.pages());
            for (P01MaterialExtractionService.ConfirmedPage page : material.pages()) {
                if (!"SUCCESS".equalsIgnoreCase(page.status()) || page.text().isBlank()) continue;
                String sourceHash = digest(page.text());
                var segment = new LargeMaterialRuntimeRepository.PageSegment(
                        digest(material.materialId() + ":" + page.pageNo()).substring(0, 32),
                        page.pageNo(), page.pageNo(), page.pageNo(), sourceHash, page.text(),
                        "COMPLETE", Map.of());
                for (LargeMaterialRuntimeRepository.AtomicFact atomic
                        : factMapper.map(material.fileName(), segment)) {
                    themes.add(atomic.factType());
                    Map<String, Object> payload = objectMapper.convertValue(
                            atomic.payload(), new TypeReference<Map<String, Object>>() {});
                    String caseFactId = digest(
                            sessionId + "|" + atomic.factType() + "|" + atomic.factKey()).substring(0, 48);
                    AnchorSource anchor = productionAnchor(atomic, candidates);
                    facts.add(new CaseMaterialFactSet.CaseMaterialFact(
                            caseFactId,
                            atomic.factType(),
                            atomic.factKey(),
                            payload,
                            List.of(new CaseMaterialFactSet.EvidenceRef(
                                    material.materialId(), material.fileName(),
                                    atomic.pageFrom(), atomic.pageTo(), anchor.id(),
                                    anchor.quote(), atomic.confidence().toPlainString()))));
                }
            }
        }
        List<String> missing = facts.isEmpty() ? List.of("NO_CONFIRMED_MATERIAL_FACT") : List.of();
        String version = digest(materials.toString()).substring(0, 24);
        return new CaseMaterialFactSet(
                digest(sessionId + "|" + version).substring(0, 48),
                sessionId,
                version,
                facts.isEmpty() ? "CASE_BLOCKED" : "CASE_READY",
                List.copyOf(themes),
                missing,
                List.of(),
                List.copyOf(facts),
                List.of());
    }

    private static AnchorSource productionAnchor(
            LargeMaterialRuntimeRepository.AtomicFact atomic, List<MaterialFieldCandidate> candidates) {
        String expectedType = "PARTY".equals(atomic.factType()) ? "PARTY_NAME" : atomic.factType();
        return candidates.stream()
                .filter(candidate -> candidate.getFieldType() != null
                        && expectedType.equals(candidate.getFieldType().name()))
                .filter(candidate -> candidate.getPageNo() == atomic.pageFrom())
                .map(candidate -> new AnchorSource(candidate.getCandidateId(), candidate.getQuote()))
                .findFirst()
                .orElse(new AnchorSource(atomic.factId(), atomic.quoteText()));
    }

    private record AnchorSource(String id, String quote) {}

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(Objects.requireNonNull(value).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("material fact digest failed", e);
        }
    }

    public record ConfirmedMaterial(
            String materialId,
            String fileName,
            List<P01MaterialExtractionService.ConfirmedPage> pages) {
        public ConfirmedMaterial {
            Objects.requireNonNull(materialId, "materialId");
            Objects.requireNonNull(fileName, "fileName");
            pages = pages == null ? List.of() : List.copyOf(pages);
        }
    }
}
