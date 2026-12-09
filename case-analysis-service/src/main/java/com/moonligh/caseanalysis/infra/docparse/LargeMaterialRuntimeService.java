package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService;
import com.moonligh.caseanalysis.service.p01p02.MaterialFieldStatusAnnotator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 将律师确认稿切为可独立重试的页段，并建立覆盖率初始记录。 */
@Service
public class LargeMaterialRuntimeService {
    private static final int PAGES_PER_SEGMENT = 2;
    /** 低于模型 map 输入上限，确保无页标的超长 OCR 原文也不会成为一个巨型页段。 */
    private static final int MAX_SEGMENT_CHARS = 12_000;
    private static final String RECTIFICATION_RISK_NOT_EXTRACTED = "RECTIFICATION_RISK_NOT_EXTRACTED";

    private final LargeMaterialRuntimeRepository repository;
    private final LargeMaterialFactMapper factMapper;
    private final MaterialConfirmationService confirmationService;
    private final AcceptanceFactExtractor acceptanceFactExtractor = new AcceptanceFactExtractor();

    public LargeMaterialRuntimeService(LargeMaterialRuntimeRepository repository, LargeMaterialFactMapper factMapper) {
        this(repository, factMapper, null);
    }

    @Autowired
    public LargeMaterialRuntimeService(
            LargeMaterialRuntimeRepository repository,
            LargeMaterialFactMapper factMapper,
            MaterialConfirmationService confirmationService) {
        this.repository = repository;
        this.factMapper = factMapper;
        this.confirmationService = confirmationService;
    }

    /** 新链路版本仅由确认稿和页段事实提取器决定，不能再依赖旧材料卡版本。 */
    public static String materialVersion(String fileName, String confirmedText) {
        return "page-facts-v1|" + (fileName == null ? "attachment" : fileName.trim()) + "|" + sha256(confirmedText == null ? "" : confirmedText);
    }

    public void prepareConfirmedMaterial(String attachmentId, String materialVersion, String confirmedText) {
        if (!StringUtils.hasText(attachmentId) || !StringUtils.hasText(materialVersion) || !StringUtils.hasText(confirmedText)) return;
        List<ConfirmedMaterialPages.PageUnit> pages = ConfirmedMaterialPages.split(confirmedText);
        List<LargeMaterialRuntimeRepository.PageSegment> segments = new ArrayList<>();
        int no = 1;
        for (int from = 0; from < pages.size(); from += PAGES_PER_SEGMENT) {
            List<ConfirmedMaterialPages.PageUnit> group = pages.subList(from, Math.min(pages.size(), from + PAGES_PER_SEGMENT));
            String text = group.stream().map(ConfirmedMaterialPages.PageUnit::text).reduce("", (a, b) -> a.isEmpty() ? b : a + "\n" + b);
            for (String part : splitByChars(text)) {
                segments.add(new LargeMaterialRuntimeRepository.PageSegment(null, no++, group.get(0).pageNo(),
                        group.get(group.size() - 1).pageNo(), sha256(part), part, "QUEUED",
                        Map.of("pageFrom", group.get(0).pageNo(), "pageTo", group.get(group.size() - 1).pageNo(), "state", "QUEUED")));
            }
        }
        repository.replaceSegments(attachmentId, materialVersion, segments);
        List<Integer> uncovered = pages.stream().map(ConfirmedMaterialPages.PageUnit::pageNo).toList();
        repository.upsertCoverage(attachmentId, materialVersion, pages.size(), pages.size(), 0, uncovered,
                Map.of("requiredThemes", List.of("PARTIES", "AMOUNT", "PAYMENT", "DELIVERY", "ACCEPTANCE", "WARRANTY")),
                "BLOCKED", "页段已创建，等待原子事实提取完成");
    }

    /** 确认稿 map 可安全重跑：先替换当前页段的事实，再按真实处理页数更新下游准入状态。 */
    public void mapConfirmedMaterial(String attachmentId, String materialVersion, String fileName) {
        List<LargeMaterialRuntimeRepository.PageSegment> segments = repository.findSegments(attachmentId, materialVersion);
        int extractedPages = 0;
        java.util.LinkedHashSet<Integer> extracted = new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> themes = new java.util.LinkedHashSet<>();
        boolean acceptanceContextFound = false;
        boolean rectificationKeywordsFound = false;
        boolean rectificationRiskFactExtracted = false;
        for (LargeMaterialRuntimeRepository.PageSegment segment : segments) {
            AcceptanceFactExtractor.Extraction extractedContext =
                    acceptanceFactExtractor.extract(segment.sourceText());
            if (extractedContext.acceptanceContext()) {
                acceptanceContextFound = true;
            }
            if (extractedContext.acceptanceContext()
                    && AcceptanceFactExtractor.containsAny(segment.sourceText(), AcceptanceFactExtractor.RECTIFICATION_TERMS)) {
                rectificationKeywordsFound = true;
            }
            List<LargeMaterialRuntimeRepository.AtomicFact> facts = annotateFacts(attachmentId, factMapper.map(fileName, segment));
            repository.replaceAtomicFacts(attachmentId, materialVersion, segment.segmentId(), facts);
            for (int page = segment.pageFrom(); page <= segment.pageTo(); page++) extracted.add(page);
            for (LargeMaterialRuntimeRepository.AtomicFact fact : facts) {
                themes.add(fact.factType());
                if (isRectificationRiskFact(fact)) {
                    rectificationRiskFactExtracted = true;
                }
            }
        }
        extractedPages = extracted.size();
        int pageTotal = segments.stream().mapToInt(s -> s.pageTo() - s.pageFrom() + 1).sum();
        // 页段重叠时按页去重；无页标的单页文本也以一个完整处理页计算。
        pageTotal = Math.max(extractedPages, pageTotal == 0 ? 0 : extractedPages);
        List<Integer> uncovered = List.of();
        Map<String, Object> coverageMeta = new LinkedHashMap<>();
        coverageMeta.put("coveredThemes", themes);
        coverageMeta.put("acceptanceContextFound", acceptanceContextFound);
        coverageMeta.put("rectificationKeywordsFound", rectificationKeywordsFound);
        coverageMeta.put("rectificationRiskFactExtracted", rectificationRiskFactExtracted);
        // 附件级只判断页段事实是否完成；案件必要主题由多附件归并后统一判定。
        String status = "EXTRACTED";
        String message = "所有页段已提取，待案件级事实归并。";
        if (rectificationKeywordsFound && !rectificationRiskFactExtracted) {
            status = "EXTRACTED_WITH_WARNING";
            coverageMeta.put("qualityWarnings", List.of(RECTIFICATION_RISK_NOT_EXTRACTED));
            message = "页段已提取，但验收整改事项未形成可用事实";
        }
        repository.upsertCoverage(attachmentId, materialVersion, pageTotal, pageTotal, extractedPages, uncovered,
                coverageMeta, status, message);
    }

    private List<LargeMaterialRuntimeRepository.AtomicFact> annotateFacts(
            String attachmentId, List<LargeMaterialRuntimeRepository.AtomicFact> facts) {
        if (confirmationService == null) {
            return facts;
        }
        return MaterialFieldStatusAnnotator.annotate(facts, confirmationService.candidates(attachmentId));
    }

    private static boolean isRectificationRiskFact(LargeMaterialRuntimeRepository.AtomicFact fact) {
        if (fact == null || !"ACCEPTANCE".equals(fact.factType()) || fact.payload() == null) {
            return false;
        }
        if (fact.payload() instanceof Map<?, ?> payload) {
            return "RECTIFICATION_RISK".equals(String.valueOf(payload.get("kind")));
        }
        return false;
    }

    /** OCR 页段的 map/reduce 入口；同一 segment 可幂等重算，结果由 factKey+segment 去重。 */
    public void mapOcrSegments(String attachmentId, String fileName, int pageTotal) {
        String version = "OCR_SHARD_V1";
        List<LargeMaterialRuntimeRepository.PageSegment> segments = repository.findSegments(attachmentId, version);
        java.util.LinkedHashSet<Integer> extracted = new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> themes = new java.util.LinkedHashSet<>();
        for (LargeMaterialRuntimeRepository.PageSegment segment : segments) {
            List<LargeMaterialRuntimeRepository.AtomicFact> facts = annotateFacts(attachmentId, factMapper.map(fileName, segment));
            repository.replaceAtomicFacts(attachmentId, version, segment.segmentId(), facts);
            for (int page = segment.pageFrom(); page <= segment.pageTo(); page++) extracted.add(page);
            for (LargeMaterialRuntimeRepository.AtomicFact fact : facts) themes.add(fact.factType());
        }
        List<Integer> uncovered = new ArrayList<>();
        for (int page = 1; page <= pageTotal; page++) if (!extracted.contains(page)) uncovered.add(page);
        List<String> required = requiredThemes(fileName);
        List<String> missing = required.stream().filter(t -> !themes.contains(t)).toList();
        String status = uncovered.isEmpty() ? (missing.isEmpty() ? "COMPLETE" : "PARTIAL_ACCEPTED") : "BLOCKED";
        repository.upsertCoverage(attachmentId, version, pageTotal, pageTotal, extracted.size(), uncovered,
                Map.of("requiredThemes", required, "coveredThemes", themes, "missingThemes", missing), status,
                uncovered.isEmpty() ? "OCR 页段和原子事实已汇总" : "仍有 OCR 页段未完成");
    }

    private static List<String> splitByChars(String text) {
        if (text.length() <= MAX_SEGMENT_CHARS) return List.of(text);
        List<String> out = new ArrayList<>();
        for (int from = 0; from < text.length();) {
            int to = Math.min(text.length(), from + MAX_SEGMENT_CHARS);
            if (to < text.length()) { int boundary = Math.max(text.lastIndexOf('\n', to), text.lastIndexOf('。', to)); if (boundary > from + MAX_SEGMENT_CHARS / 2) to = boundary + 1; }
            out.add(text.substring(from, to)); from = to;
        }
        return out;
    }

    /** 覆盖率按材料类型计算，不能要求每一份附件都同时具备合同、验收和付款主题。 */
    private static List<String> requiredThemes(String fileName) {
        return switch (MaterialTypeRouter.classify(fileName, "")) {
            case CONTRACT -> List.of("PARTY", "AMOUNT", "PAYMENT");
            case ACCEPTANCE -> List.of("PARTY", "ACCEPTANCE");
            case RECONCILIATION -> List.of("PARTY", "AMOUNT");
            case OTHER -> List.of();
        };
    }

    private static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) out.append(String.format("%02x", b));
            return out.toString();
        } catch (Exception e) { throw new IllegalStateException("页段哈希失败", e); }
    }
}
