package com.moonligh.caseanalysis.infra.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawCaseSearchService;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawStatuteSearchService;
import com.moonligh.caseanalysis.infra.pkulaw.RetrievalSourceMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 只读检索实现：法规/案例默认北大法宝 MCP（可回落 Milvus）。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class LegalRagServiceImpl implements LegalRagService {

    private final RagProperties ragProperties;
    private final RagKnowledgeResolver ragKnowledgeResolver;
    private final QueryEmbeddingClient queryEmbeddingClient;
    private final MilvusChunkSearcher milvusChunkSearcher;
    private final RagChunkHydrator ragChunkHydrator;
    private final ObjectMapper objectMapper;
    private final PkuLawProperties pkuLawProperties;
    private final PkuLawCaseSearchService pkuLawCaseSearchService;
    private final PkuLawStatuteSearchService pkuLawStatuteSearchService;

    @Override
    public List<DocumentPanelItem> searchStatutes(String caseText) {
        if (!StringUtils.hasText(caseText)) {
            return List.of();
        }
        String source = RetrievalSourceMode.normalize(pkuLawProperties.getStatuteSource());
        if (RetrievalSourceMode.isSelf(source) || !pkuLawProperties.isEnabled()) {
            return search(caseText, ragKnowledgeResolver.resolveStatuteKnowledge(), ragProperties.getStatuteTopK(), true);
        }
        List<DocumentPanelItem> pku = List.of();
        try {
            pku = pkuLawStatuteSearchService.searchStatutes(caseText);
        } catch (Exception e) {
            log.warn("北大法宝法规检索异常: {}", e.getMessage());
        }
        if (!pku.isEmpty()) {
            log.info("法规检索完成（MCP/北大法宝），itemCount={}", pku.size());
            return pku;
        }
        if (RetrievalSourceMode.isMcp(source)) {
            log.info("MCP 无法规命中且未开启自建回落（statute-source={}）", source);
            return List.of();
        }
        return search(caseText, ragKnowledgeResolver.resolveStatuteKnowledge(), ragProperties.getStatuteTopK(), true);
    }

    @Override
    public List<DocumentPanelItem> searchStatutesIncludingHistoricalCandidates(String caseText, LocalDate behaviorDate) {
        if (!StringUtils.hasText(caseText) || !pkuLawProperties.isEnabled()
                || RetrievalSourceMode.isSelf(RetrievalSourceMode.normalize(pkuLawProperties.getStatuteSource()))) {
            return List.of();
        }
        try {
            return pkuLawStatuteSearchService.searchStatutesIncludingHistoricalCandidates(caseText, behaviorDate);
        } catch (Exception e) {
            log.warn("北大法宝历史法规候选补检异常: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<DocumentPanelItem> searchCases(String caseText) {
        if (!StringUtils.hasText(caseText)) {
            return List.of();
        }
        String source = RetrievalSourceMode.normalize(pkuLawProperties.getCaseSource());
        if (RetrievalSourceMode.isSelf(source) || !pkuLawProperties.isEnabled()) {
            return search(caseText, ragKnowledgeResolver.resolveCaseKnowledge(), ragProperties.getCaseTopK(), false);
        }
        List<DocumentPanelItem> pku = List.of();
        try {
            pku = pkuLawCaseSearchService.searchCases(caseText);
        } catch (Exception e) {
            log.warn("北大法宝案例检索异常: {}", e.getMessage());
        }
        if (!pku.isEmpty()) {
            log.info("案例检索完成（MCP/北大法宝），itemCount={}", pku.size());
            return pku;
        }
        if (RetrievalSourceMode.isMcp(source)) {
            log.info("MCP 无案例命中且未开启自建回落（case-source={}）", source);
            return List.of();
        }
        return search(caseText, ragKnowledgeResolver.resolveCaseKnowledge(), ragProperties.getCaseTopK(), false);
    }

    private List<DocumentPanelItem> search(String caseText,
                                           Optional<RagKnowledgeMeta> knowledgeOpt,
                                           int topK,
                                           boolean statute) {
        if (!StringUtils.hasText(caseText) || knowledgeOpt.isEmpty()) {
            return List.of();
        }
        RagKnowledgeMeta knowledge = knowledgeOpt.get();
        if (knowledge.embeddingModelId() == null) {
            log.warn("知识库缺少 embeddingModelId，ragId={}", knowledge.ragId());
            return List.of();
        }
        Optional<List<Float>> vectorOpt = queryEmbeddingClient.embed(caseText, knowledge.embeddingModelId());
        if (vectorOpt.isEmpty()) {
            return List.of();
        }
        List<RetrievedHit> hits = milvusChunkSearcher.search(knowledge.collectionName(), vectorOpt.get(), Math.max(1, topK));
        List<RetrievedChunk> chunks = ragChunkHydrator.hydrate(hits);
        List<DocumentPanelItem> items = new ArrayList<>();
        for (RetrievedChunk chunk : chunks) {
            items.add(statute ? toStatuteItem(chunk) : toCaseItem(chunk));
        }
        log.info("RAG 检索完成，ragId={}, statute={}, itemCount={}", knowledge.ragId(), statute, items.size());
        return items;
    }

    private DocumentPanelItem toStatuteItem(RetrievedChunk chunk) {
        JsonNode meta = parseMeta(chunk.metadataJson());
        String lawName = text(meta, "law_name");
        if (!StringUtils.hasText(lawName)) {
            lawName = text(meta, "lawName");
        }
        if (!StringUtils.hasText(lawName)) {
            lawName = chunk.documentName();
        }
        if (!StringUtils.hasText(lawName)) {
            lawName = "相关法规";
        }
        String articleNo = text(meta, "article_number");
        if (!StringUtils.hasText(articleNo)) {
            articleNo = text(meta, "articleNo");
        }
        DocumentPanelItem item = DocumentPanelItem.statute(lawName, articleNo, chunk.content(), null);
        item.setChunkId(chunk.chunkId());
        item.setScore(chunk.score());
        return item;
    }

    private DocumentPanelItem toCaseItem(RetrievedChunk chunk) {
        JsonNode meta = parseMeta(chunk.metadataJson());
        String title = chunk.documentName();
        if (!StringUtils.hasText(title)) {
            title = text(meta, "case_name");
        }
        if (!StringUtils.hasText(title)) {
            title = text(meta, "document_name");
        }
        if (!StringUtils.hasText(title)) {
            title = "参考案例";
        }
        String caseNo = text(meta, "case_no");
        if (!StringUtils.hasText(caseNo)) {
            caseNo = text(meta, "caseNo");
        }
        String summary = chunk.content();
        if (StringUtils.hasText(summary) && summary.length() > 500) {
            summary = summary.substring(0, 500) + "…";
        }
        DocumentPanelItem item = DocumentPanelItem.referenceCase(title, caseNo, summary, null);
        item.setChunkId(chunk.chunkId());
        item.setScore(chunk.score());
        return item;
    }

    private JsonNode parseMeta(String metadataJson) {
        if (!StringUtils.hasText(metadataJson)) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(metadataJson);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private static String text(JsonNode meta, String field) {
        if (meta == null || !meta.has(field) || meta.get(field).isNull()) {
            return null;
        }
        String v = meta.get(field).asText();
        return StringUtils.hasText(v) ? v : null;
    }
}
