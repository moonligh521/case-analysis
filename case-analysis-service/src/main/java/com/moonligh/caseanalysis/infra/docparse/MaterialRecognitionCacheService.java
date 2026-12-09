package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 识别结果按 contentHash + 管线指纹复用，MySQL 为权威缓存。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class MaterialRecognitionCacheService {

    static final String TTL_INDEX_NAME = "recognize_cache_updatedAt_ttl";

    private final OcrProperties ocrProperties;
    private final JdbcTemplate jdbc;
    private final JdbcJsonCodec json;

    public boolean isEnabled() {
        return ocrProperties.isRecognizeCacheEnabled();
    }

    /**
     * @return TTL 秒数；{@code ttlDays <= 0} 时表示不建过期索引
     */
    static Optional<Long> ttlExpireAfterSeconds(int ttlDays) {
        if (ttlDays <= 0) {
            return Optional.empty();
        }
        return Optional.of(ttlDays * 24L * 3600L);
    }

    public Optional<RecognitionResult> find(String contentHash) {
        if (!isEnabled() || !StringUtils.hasText(contentHash)) {
            return Optional.empty();
        }
        String key = cacheKey(contentHash);
        try {
            List<RecognitionResult> rows = jdbc.query("""
                    SELECT result_json FROM legal_material_recognition_cache
                     WHERE cache_key=? AND (expires_at IS NULL OR expires_at>NOW(3))
                    """, (rs, n) -> fromDocument(
                            json.read(rs.getString("result_json"), MaterialRecognitionCacheDocument.class)), key);
            if (rows.isEmpty()) {
                return Optional.empty();
            }
            RecognitionResult restored = rows.get(0);
            if (!isReusable(restored)) {
                return Optional.empty();
            }
            log.info(
                    "识别缓存命中(mysql) hashPrefix={}, pipeline={}, fp={}",
                    prefix(contentHash),
                    pipelineVersion(),
                    RecognitionFingerprint.describe(ocrProperties));
            return Optional.of(copyWithCacheHint(ensureDerived(restored)));
        } catch (Exception e) {
            log.warn("识别缓存读取失败 hashPrefix={}, message={}", prefix(contentHash), e.getMessage());
            return Optional.empty();
        }
    }

    public void put(RecognitionResult result) {
        if (!isEnabled() || result == null || !StringUtils.hasText(result.getContentHash())) {
            return;
        }
        if (!isReusable(result)) {
            return;
        }
        String key = cacheKey(result.getContentHash());
        RecognitionResult slim = stripHeavy(result);
        try {
            LocalDateTime expires = ocrProperties.getRecognizeCacheTtlDays() <= 0
                    ? null : LocalDateTime.now().plusDays(ocrProperties.getRecognizeCacheTtlDays());
            jdbc.update("""
                    INSERT INTO legal_material_recognition_cache
                      (cache_key,content_hash,pipeline_version,status,page_total,page_success,result_json,expires_at)
                    VALUES(?,?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE status=VALUES(status),page_total=VALUES(page_total),
                      page_success=VALUES(page_success),result_json=VALUES(result_json),
                      expires_at=VALUES(expires_at),update_dt=CURRENT_TIMESTAMP(3)
                    """, key, slim.getContentHash(), pipelineVersion(), slim.getStatus().name(), slim.getPageTotal(),
                    slim.getPageSuccess(), json.write(toDocument(key, slim)),
                    expires == null ? null : Timestamp.valueOf(expires));
            log.info(
                    "识别缓存已写入 hashPrefix={}, pipeline={}, fp={}, pages={}",
                    prefix(result.getContentHash()),
                    pipelineVersion(),
                    RecognitionFingerprint.describe(ocrProperties),
                    slim.getPageTotal());
        } catch (Exception e) {
            log.warn("识别缓存写入失败 hashPrefix={}, message={}", prefix(result.getContentHash()), e.getMessage());
        }
    }

    /** MySQL 无 TTL 索引，分批清理避免大事务。 */
    @Scheduled(cron = "0 30 3 * * ?")
    public void evictExpired() {
        if (!isEnabled() || ocrProperties.getRecognizeCacheTtlDays() <= 0) return;
        int deleted = jdbc.update("DELETE FROM legal_material_recognition_cache WHERE expires_at<NOW(3) LIMIT 1000");
        if (deleted > 0) log.info("清理过期识别缓存 rows={}", deleted);
    }

    String cacheKey(String contentHash) {
        return RecognitionFingerprint.cacheKey(contentHash, ocrProperties);
    }

    private String pipelineVersion() {
        String v = ocrProperties.getRecognizePipelineVersion();
        return StringUtils.hasText(v) ? v.trim() : "v1";
    }

    static boolean isReusable(RecognitionResult r) {
        if (r == null || r.getStatus() == null) {
            return false;
        }
        return r.getStatus() == RecognizeJobStatus.SUCCESS
                || r.getStatus() == RecognizeJobStatus.PARTIAL
                || r.getStatus() == RecognizeJobStatus.TRUNCATED;
    }

    /** 缓存命中只打日志；下发前过滤历史 warning 中的截断/缓存等技术文案。 */
    private RecognitionResult copyWithCacheHint(RecognitionResult r) {
        return r.toBuilder()
                .warnings(RecognitionUserWarnings.filter(r.getWarnings()))
                .chunks(null)
                .elements(null)
                .build();
    }

    private RecognitionResult ensureDerived(RecognitionResult r) {
        return ensureChunks(ensureElements(r));
    }

    private RecognitionResult ensureElements(RecognitionResult r) {
        if (r == null) {
            return null;
        }
        if (r.getElements() != null) {
            return r;
        }
        List<PageElement> els = PageElementElevator.elevate(r);
        return r.toBuilder().elements(List.copyOf(els)).build();
    }

    private RecognitionResult ensureChunks(RecognitionResult r) {
        if (r == null || !ocrProperties.isChunkIndexEnabled()) {
            return r;
        }
        if (r.getChunks() != null && !r.getChunks().isEmpty()) {
            return r;
        }
        return r.toBuilder().chunks(MaterialChunkIndexer.index(r, ocrProperties)).build();
    }

    private RecognitionResult stripHeavy(RecognitionResult r) {
        List<RecognizedPage> pages = new ArrayList<>();
        if (r.getPages() != null) {
            for (RecognizedPage p : r.getPages()) {
                pages.add(RecognizedPage.builder()
                        .pageNo(p.getPageNo())
                        .route(p.getRoute())
                        .status(p.getStatus())
                        .nativeText(p.getNativeText())
                        .ocrText(p.getOcrText())
                        .mergedText(p.getMergedText())
                        .nativeQuality(p.getNativeQuality())
                        .failReason(p.getFailReason())
                        .userHint(p.getUserHint())
                        .previewPng(null)
                        .previewUrl(p.getPreviewUrl())
                        .ocrModel(p.getOcrModel())
                        .layoutKind(p.getLayoutKind())
                        .layoutConfidence(p.getLayoutConfidence())
                        .regions(null)
                        .recognizeStrategy(p.getRecognizeStrategy())
                        .fallbackUsed(p.getFallbackUsed())
                        .qualityProfile(p.getQualityProfile())
                        .blocks(p.getBlocks())
                        .ocrConfidence(p.getOcrConfidence())
                        .ocrEngine(p.getOcrEngine())
                        .ocrModelVersion(p.getOcrModelVersion())
                        .preprocessingTransforms(p.getPreprocessingTransforms())
                        .routeReasons(p.getRouteReasons())
                        .secondaryOcrText(p.getSecondaryOcrText())
                        .secondaryOcrEngine(p.getSecondaryOcrEngine())
                        .secondaryOcrModel(p.getSecondaryOcrModel())
                        .secondaryBlocks(p.getSecondaryBlocks())
                        .build());
            }
        }
        return RecognitionResult.builder()
                .fileName(r.getFileName())
                .contentHash(r.getContentHash())
                .status(r.getStatus())
                .pageTotal(r.getPageTotal())
                .pageSuccess(r.getPageSuccess())
                .unreadablePages(r.getUnreadablePages())
                .warnings(r.getWarnings())
                .pages(List.copyOf(pages))
                .digest(r.getDigest())
                .digestTruncated(r.isDigestTruncated())
                .digestCharCount(r.getDigestCharCount())
                .digestStrategy(r.getDigestStrategy())
                .digestPriorityPageCount(r.getDigestPriorityPageCount())
                .digestIndexPageCount(r.getDigestIndexPageCount())
                .textForLegacy(r.getTextForLegacy())
                .pagePreviewUrls(r.getPagePreviewUrls())
                .sourceFormat(r.getSourceFormat())
                .continuousText(r.getContinuousText())
                .stitchJoins(r.getStitchJoins())
                .stitchHeadersStripped(r.getStitchHeadersStripped())
                .chunks(null)
                .elements(null)
                .blocks(r.getBlocks())
                .conflicts(r.getConflicts())
                .schemaVersion(r.getSchemaVersion())
                .pipelineVersion(r.getPipelineVersion())
                .legalFields(r.getLegalFields())
                .build();
    }

    private MaterialRecognitionCacheDocument toDocument(String id, RecognitionResult r) {
        List<MaterialRecognitionCacheDocument.CachedPage> pages = new ArrayList<>();
        if (r.getPages() != null) {
            for (RecognizedPage p : r.getPages()) {
                pages.add(MaterialRecognitionCacheDocument.CachedPage.builder()
                        .pageNo(p.getPageNo())
                        .route(p.getRoute())
                        .status(p.getStatus())
                        .nativeText(p.getNativeText())
                        .ocrText(p.getOcrText())
                        .mergedText(p.getMergedText())
                        .nativeQuality(p.getNativeQuality())
                        .failReason(p.getFailReason())
                        .userHint(p.getUserHint())
                        .previewUrl(p.getPreviewUrl())
                        .ocrModel(p.getOcrModel())
                        .layoutKind(p.getLayoutKind())
                        .layoutConfidence(p.getLayoutConfidence())
                        .recognizeStrategy(p.getRecognizeStrategy())
                        .fallbackUsed(p.getFallbackUsed())
                        .qualityProfile(p.getQualityProfile())
                        .blocks(p.getBlocks())
                        .ocrConfidence(p.getOcrConfidence())
                        .ocrEngine(p.getOcrEngine())
                        .ocrModelVersion(p.getOcrModelVersion())
                        .preprocessingTransforms(p.getPreprocessingTransforms())
                        .routeReasons(p.getRouteReasons())
                        .secondaryOcrText(p.getSecondaryOcrText())
                        .secondaryOcrEngine(p.getSecondaryOcrEngine())
                        .secondaryOcrModel(p.getSecondaryOcrModel())
                        .secondaryBlocks(p.getSecondaryBlocks())
                        .build());
            }
        }
        return MaterialRecognitionCacheDocument.builder()
                .id(id)
                .contentHash(r.getContentHash())
                .pipelineVersion(pipelineVersion())
                .status(r.getStatus())
                .fileName(r.getFileName())
                .pageTotal(r.getPageTotal())
                .pageSuccess(r.getPageSuccess())
                .unreadablePages(r.getUnreadablePages())
                .warnings(r.getWarnings())
                .digest(r.getDigest())
                .digestTruncated(r.isDigestTruncated())
                .digestCharCount(r.getDigestCharCount())
                .digestStrategy(r.getDigestStrategy())
                .digestPriorityPageCount(r.getDigestPriorityPageCount())
                .digestIndexPageCount(r.getDigestIndexPageCount())
                .textForLegacy(r.getTextForLegacy())
                .pagePreviewUrls(r.getPagePreviewUrls())
                .sourceFormat(r.getSourceFormat())
                .continuousText(r.getContinuousText())
                .stitchJoins(r.getStitchJoins())
                .stitchHeadersStripped(r.getStitchHeadersStripped())
                .blocks(r.getBlocks())
                .conflicts(r.getConflicts())
                .schemaVersion(r.getSchemaVersion())
                .legalFields(r.getLegalFields())
                .pages(pages)
                .updatedAt(Instant.now())
                .build();
    }

    private RecognitionResult fromDocument(MaterialRecognitionCacheDocument doc) {
        List<RecognizedPage> pages = new ArrayList<>();
        if (doc.getPages() != null) {
            for (MaterialRecognitionCacheDocument.CachedPage p : doc.getPages()) {
                pages.add(RecognizedPage.builder()
                        .pageNo(p.getPageNo())
                        .route(p.getRoute())
                        .status(p.getStatus())
                        .nativeText(p.getNativeText())
                        .ocrText(p.getOcrText())
                        .mergedText(p.getMergedText())
                        .nativeQuality(p.getNativeQuality())
                        .failReason(p.getFailReason())
                        .userHint(p.getUserHint())
                        .previewUrl(p.getPreviewUrl())
                        .ocrModel(p.getOcrModel())
                        .layoutKind(p.getLayoutKind())
                        .layoutConfidence(p.getLayoutConfidence())
                        .recognizeStrategy(p.getRecognizeStrategy())
                        .fallbackUsed(p.getFallbackUsed())
                        .qualityProfile(p.getQualityProfile())
                        .blocks(p.getBlocks())
                        .ocrConfidence(p.getOcrConfidence())
                        .ocrEngine(p.getOcrEngine())
                        .ocrModelVersion(p.getOcrModelVersion())
                        .preprocessingTransforms(p.getPreprocessingTransforms())
                        .routeReasons(p.getRouteReasons())
                        .secondaryOcrText(p.getSecondaryOcrText())
                        .secondaryOcrEngine(p.getSecondaryOcrEngine())
                        .secondaryOcrModel(p.getSecondaryOcrModel())
                        .secondaryBlocks(p.getSecondaryBlocks())
                        .build());
            }
        }
        return RecognitionResult.builder()
                .fileName(doc.getFileName())
                .contentHash(doc.getContentHash())
                .status(doc.getStatus())
                .pageTotal(doc.getPageTotal())
                .pageSuccess(doc.getPageSuccess())
                .unreadablePages(doc.getUnreadablePages())
                .warnings(doc.getWarnings())
                .pages(List.copyOf(pages))
                .digest(doc.getDigest())
                .digestTruncated(doc.isDigestTruncated())
                .digestCharCount(doc.getDigestCharCount())
                .digestStrategy(doc.getDigestStrategy())
                .digestPriorityPageCount(doc.getDigestPriorityPageCount())
                .digestIndexPageCount(doc.getDigestIndexPageCount())
                .textForLegacy(doc.getTextForLegacy())
                .pagePreviewUrls(doc.getPagePreviewUrls())
                .sourceFormat(doc.getSourceFormat())
                .continuousText(doc.getContinuousText())
                .stitchJoins(doc.getStitchJoins())
                .stitchHeadersStripped(doc.getStitchHeadersStripped())
                .blocks(doc.getBlocks())
                .conflicts(doc.getConflicts())
                .schemaVersion(doc.getSchemaVersion())
                .pipelineVersion(doc.getPipelineVersion())
                .legalFields(doc.getLegalFields())
                .build();
    }

    private static String prefix(String hash) {
        if (!StringUtils.hasText(hash)) {
            return "";
        }
        return hash.length() <= 12 ? hash : hash.substring(0, 12);
    }
}
