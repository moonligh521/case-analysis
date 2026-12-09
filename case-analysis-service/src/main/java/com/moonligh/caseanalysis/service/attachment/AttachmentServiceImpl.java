package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.infra.docparse.AttachmentMetaStore;
import com.moonligh.caseanalysis.infra.docparse.MaterialChunkIndexer;
import com.moonligh.caseanalysis.infra.docparse.MaterialElementConsumer;
import com.moonligh.caseanalysis.infra.docparse.MaterialRecognitionCacheService;
import com.moonligh.caseanalysis.infra.docparse.MaterialRecognitionService;
import com.moonligh.caseanalysis.infra.docparse.PagePreviewUploader;
import com.moonligh.caseanalysis.infra.docparse.RecognitionDisplayText;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognitionUserWarnings;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevisionService;
import com.moonligh.caseanalysis.infra.docparse.OcrReviewService;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import com.moonligh.caseanalysis.infra.ocr.OcrArtifactAssembler;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.material.AttachmentBindingCommand;
import com.moonligh.caseanalysis.material.AttachmentPolishPort;
import com.moonligh.caseanalysis.material.AttachmentRef;
import com.moonligh.caseanalysis.material.MaterialConfirmEvalPort;
import com.moonligh.caseanalysis.material.MaterialConfirmation;
import com.moonligh.caseanalysis.material.MaterialService;
import com.moonligh.caseanalysis.material.RecognitionOptions;
import com.moonligh.caseanalysis.material.UploadCommand;
import com.moonligh.caseanalysis.material.UploadCompleteCommand;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 附件服务实现：上传 MinIO、本地解析正文；证据路径落识别原文（不润色、默认不整理）。
 * <p>
 * 起草附件上传路径可自动问题润色；纯用户输入不走本类，由用户手动点「问题润色」。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class AttachmentServiceImpl implements AttachmentService {

    /** 文书起草单文件上限：20MB */
    private static final long MAX_BYTES_DRAFT = 20L * 1024 * 1024;
    /** 案情证据单文件上限：100MB（与需求一致） */
    private static final long MAX_BYTES_EVIDENCE = 100L * 1024 * 1024;
    /** 起草时全部附件摘录合计字数上限 */
    static final int EXCERPT_TOTAL_MAX = 60_000;
    /** 单文件返回前端 / 自动润色 / 起草摘录字数上限 */
    /** 单附件返回正文上限（轻清洗全文；超长仍截断并标 truncated） */
    static final int EXCERPT_PER_FILE_MAX = 200_000;

    /** 对象存储与材料目录；上传不再直连 MinIO 客户端。 */
    private final com.moonligh.caseanalysis.material.AttachmentService materialAttachments;
    private final MaterialService materialService;
    private final OcrArtifactAssembler ocrArtifactAssembler;
    /** 文档/图片正文抽取（含 OCR） */
    private final DocumentTextExtractor documentTextExtractor;
    private final OcrProperties ocrProperties;
    private final PagePreviewUploader pagePreviewUploader;
    private final MaterialRecognitionCacheService recognitionCache;
    private final AttachmentMetaStore attachmentMetaStore;
    /** 起草润色；start 装配 draft 实现，单测可不提供。 */
    private final ObjectProvider<AttachmentPolishPort> attachmentPolishPort;
    private final MaterialUserRevisionService revisionService;
    private final OcrReviewService ocrReviewService;
    /** 超大材料页段/覆盖率运行时；确认稿落库后先建立可恢复输入资产。 */
    private final com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeService largeMaterialRuntimeService;
    private final com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository largeMaterialRuntimeRepository;
    private final com.moonligh.caseanalysis.infra.docparse.ObjectStoragePdfOcrService objectStoragePdfOcrService;
    private final com.moonligh.caseanalysis.infra.docparse.OcrShardWorker ocrShardWorker;
    /** 附件确认旁路评测；start 装配 analysis 实现，单测可不提供。 */
    private final ObjectProvider<MaterialConfirmEvalPort> materialConfirmEvalPort;
    private final com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService materialConfirmationService;
    private final com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService p01ExtractionService =
            new com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService();

    private final ConcurrentHashMap<String, AttachmentRecord> store = new ConcurrentHashMap<>();
    /** 每页完成只更新内存；按附件节流写进度，避免 OCR 工作线程被 MySQL 写入拖慢。 */
    private final ConcurrentHashMap<String, Long> progressPersistAtMs = new ConcurrentHashMap<>();
    /** 正在排队或执行的确认后整理，防止同一实例内重复确认并发入队。 */
    private final ConcurrentHashMap<String, Boolean> organizeInFlight = new ConcurrentHashMap<>();
    /** 已从会话移除的附件不得再发布 OCR 或确认后整理结果。 */
    private final ConcurrentHashMap<String, Boolean> analysisCancelledAttachments = new ConcurrentHashMap<>();
    /**
     * 附件级整理槽位（公平）：每个附件占 1，长文件不再堵住短材料。
     * 由 {@link #initOrganizeScheduling()} 按 organize-attachment-parallelism 初始化。
     */
    private Semaphore organizeAttachmentSlots;
    /** 整理任务线程池；实际并发由 {@link #organizeAttachmentSlots} 加权限流。 */
    private ExecutorService organizePool;
    /** 持久 OCR shard 队列调度；DB claim/lease 保证跨实例幂等。 */
    private OcrShardQueueScheduler ocrShardQueueScheduler;
    private OcrAttachmentStatusPersistence ocrAttachmentStatusPersistence;
    /** 证据异步识别线程池：排队执行，一次只解析一份文件（页内 OCR 仍可并行） */
    private final ExecutorService recognizePool = Executors.newFixedThreadPool(1, r -> {
        Thread t = new Thread(r, "attach-recognize");
        t.setDaemon(true);
        return t;
    });

    @PostConstruct
    void initOrganizeScheduling() {
        int slots = Math.max(1, ocrProperties.getOrganizeAttachmentParallelism());
        organizeAttachmentSlots = new Semaphore(slots, true);
        // 池线程数 ≥ 槽位，入队任务可在 acquire 上等待而不饿死后续提交
        int poolSize = Math.max(slots, Math.max(8, ocrProperties.getOrganizeChunkParallelism()));
        organizePool = Executors.newFixedThreadPool(poolSize, r -> {
            Thread t = new Thread(r, "attach-organize");
            t.setDaemon(true);
            return t;
        });
        ocrShardQueueScheduler = new OcrShardQueueScheduler(
                largeMaterialRuntimeRepository,
                recognizePool,
                item -> runObjectShardOcr(item.attachmentId(), item.fileName(), item.pageTotal()));
        ocrAttachmentStatusPersistence = new OcrAttachmentStatusPersistence(attachmentMetaStore);
        log.info(
                "上下文整理调度已初始化 attachmentSlots={} chunkParallelism={} poolSize={}",
                slots,
                ocrProperties.getOrganizeChunkParallelism(),
                poolSize);
    }

    @Override
    public AttachmentUploadRes uploadAndExtract(MultipartFile file) {
        return uploadInternal(file, true, MAX_BYTES_DRAFT, "单文件最大 20MB", false);
    }

    @Override
    public AttachmentUploadRes uploadAndRecognize(MultipartFile file) {
        return uploadAndRecognize(file, false);
    }

    @Override
    public AttachmentUploadRes uploadAndRecognize(MultipartFile file, boolean forceRecognize) {
        return uploadInternal(file, false, MAX_BYTES_EVIDENCE, "单文件最大 100MB", forceRecognize);
    }

    @Override
    public AttachmentUploadRes registerObjectForOcr(String storageKey, String fileName, String contentType) {
        if (!StringUtils.hasText(storageKey) || !StringUtils.hasText(fileName)) throw new IllegalArgumentException("对象引用或文件名不能为空");
        if (!fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) throw new IllegalArgumentException("大材料对象引用 OCR 当前仅支持 PDF");
        String attachmentId = UUID.randomUUID().toString().replace("-", "");
        materialAttachments.adopt(new AttachmentRef(
                attachmentId, fileName, contentType, 0L, null, storageKey, null, null, Instant.now()));
        materialAttachments.completeUpload(
                attachmentId, UploadCompleteCommand.existing(storageKey, 0, contentType, null));
        int pageTotal = objectStoragePdfOcrService.pageCount(storageKey);
        AttachmentRecord record = AttachmentRecord.builder().attachmentId(attachmentId).fileName(fileName).contentType(contentType)
                .storageKey(storageKey).extractStatus(AttachmentExtractStatusEnum.OCR_PENDING).organizeStatus("PENDING")
                .message("已创建 " + pageTotal + " 页 OCR 页段任务").recognizeDonePages(0).recognizeTotalPages(pageTotal).build();
        store.put(attachmentId, record); persistMeta(record);
        largeMaterialRuntimeRepository.createOcrShards(attachmentId, storageKey, pageTotal, 20);
        ensureObjectOcrScheduled(attachmentId);
        return toUploadRes(record, AttachmentExtractStatusEnum.OCR_PENDING.getCode(), null, pageTotal, List.of());
    }

    private void runObjectShardOcr(String attachmentId, String fileName, int pageTotal) {
        int completed = 0;
        while (ocrShardWorker.runNext(attachmentId, fileName)) {
            completed = Math.min(pageTotal, completed + 20); updateRecognizeProgress(attachmentId, completed, pageTotal);
        }
        String terminal = largeMaterialRuntimeRepository.ocrTerminalStatus(attachmentId);
        OcrAttachmentStatusPersistence persistence = ocrAttachmentStatusPersistence == null
                ? new OcrAttachmentStatusPersistence(attachmentMetaStore)
                : ocrAttachmentStatusPersistence;
        AttachmentRecord persisted = persistence.persist(attachmentId, terminal, pageTotal);
        if (persisted != null) {
            store.put(attachmentId, persisted);
        }
    }

    @Override public void cancelObjectOcr(String attachmentId) {
        largeMaterialRuntimeRepository.cancelOcrShards(attachmentId);
        store.computeIfPresent(attachmentId, (id, rec) -> { rec.setMessage("OCR 页段任务已取消"); rec.setExtractStatus(AttachmentExtractStatusEnum.OCR_PENDING); persistMeta(rec); return rec; });
    }

    @Override public void cancelForAnalysis(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) return;
        String id = attachmentId.trim();
        analysisCancelledAttachments.put(id, Boolean.TRUE);
        largeMaterialRuntimeRepository.cancelOcrShards(id);
        store.computeIfPresent(id, (key, rec) -> {
            rec.setOrganizeStatus("CANCELLED");
            rec.setMessage("已从当前案情分析会话移除，已取消未完成的识别和页段事实提取");
            persistMeta(rec);
            return rec;
        });
    }
    @Override public void resumeObjectOcr(String attachmentId) {
        AttachmentRecord rec = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在"));
        largeMaterialRuntimeRepository.resumeOcrShards(attachmentId);
        attachmentMetaStore.resetOcrPending(attachmentId, "OCR 页段已重新入队");
        rec.setExtractStatus(AttachmentExtractStatusEnum.OCR_PENDING);
        rec.setMessage("OCR 页段已重新入队");
        ensureObjectOcrScheduled(rec.getAttachmentId());
    }

    @Override
    public void ensureObjectOcrScheduled(String attachmentId) {
        if (!StringUtils.hasText(attachmentId) || ocrShardQueueScheduler == null) {
            return;
        }
        var queued = largeMaterialRuntimeRepository.findRecoverableOcrAttachment(attachmentId.trim());
        if (queued != null) {
            ocrShardQueueScheduler.kickAfterCommit(queued);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverObjectOcrQueueOnStartup() {
        try {
            reconcileObjectOcrQueue();
        } catch (RuntimeException error) {
            log.warn("启动 OCR 队列恢复失败，将依赖定时 reconcile：{}", error.toString());
        }
    }

    @Scheduled(fixedDelayString = "${legal-ai.material.ocr-shard-reconcile-delay-ms:30000}")
    public int reconcileObjectOcrQueue() {
        if (ocrShardQueueScheduler == null) {
            return 0;
        }
        try {
            return ocrShardQueueScheduler.reconcile(100);
        } catch (RuntimeException error) {
            log.warn("OCR 队列 reconcile 失败：{}", error.toString());
            return 0;
        }
    }

    @Override
    public java.util.Map<String, Object> ocrProgress(String attachmentId) {
        return largeMaterialRuntimeRepository.ocrProgress(attachmentId);
    }

    /**
     * 上传 → 识别/解析 →（可选）自动润色 → 返回正文与无法识别页提示。
     * <p>证据路径且开启 recognize-async：先落 MinIO 并返回 OCR_PENDING，后台识别并更新进度。
     */
    private AttachmentUploadRes uploadInternal(
            MultipartFile file, boolean autoPolish, long maxBytes, String sizeHint, boolean forceRecognize) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException(sizeHint);
        }
        String fileName = StringUtils.hasText(file.getOriginalFilename())
                ? file.getOriginalFilename()
                : "unnamed";
        String contentType = StringUtils.hasText(file.getContentType())
                ? file.getContentType()
                : "application/octet-stream";

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception e) {
            throw new IllegalStateException("读取上传文件失败：" + e.getMessage(), e);
        }

        String contentHash = MaterialRecognitionService.sha256Hex(bytes);
        AttachmentRef stored = storeOriginal(fileName, contentType, bytes, contentHash);
        String attachmentId = stored.attachmentId();
        String storageKey = stored.objectKey();

        boolean asyncRecognize = !autoPolish
                && ocrProperties.isRecognizeAsyncEnabled()
                && isPdfOrImage(fileName, contentType);
        if (asyncRecognize) {
            AttachmentRecord pending = AttachmentRecord.builder()
                    .attachmentId(attachmentId)
                    .fileName(fileName)
                    .contentType(contentType)
                    .storageKey(storageKey)
                    .contentHash(contentHash)
                    .extractStatus(AttachmentExtractStatusEnum.OCR_PENDING)
                    .message("识别进行中，请稍候…")
                    .organizeStatus("SKIPPED")
                    .recognizeDonePages(0)
                    .recognizeTotalPages(0)
                    .build();
            store.put(attachmentId, pending);
            persistMeta(pending);
            final byte[] jobBytes = bytes;
            final String fname = fileName;
            final String ctype = contentType;
            final String aid = attachmentId;
            LlmUsageAttribution recognizeAttr = attributionForAttachment(aid);
            AfterCommitTaskScheduler.schedule(
                    () -> LlmUsageScope.runWith(
                            recognizeAttr,
                            () -> runRecognizeAsync(aid, jobBytes, fname, ctype, forceRecognize)),
                    recognizePool);
            log.info(
                    "附件已入队异步识别 attachmentId={}, fileName={}, force={}, storageKey={}",
                    attachmentId,
                    fileName,
                    forceRecognize,
                    storageKey);
            return toUploadRes(pending, AttachmentExtractStatusEnum.OCR_PENDING.getCode(), null, null, null);
        }

        return LlmUsageScope.runWith(attributionForAttachment(attachmentId), () -> {
            ExtractResult extracted =
                    documentTextExtractor.extract(bytes, fileName, contentType, null, forceRecognize);
            return finishSyncUpload(
                    attachmentId, storageKey, fileName, contentType, contentHash, extracted, autoPolish, forceRecognize);
        });
    }

    private AttachmentUploadRes finishSyncUpload(
            String attachmentId,
            String storageKey,
            String fileName,
            String contentType,
            String contentHash,
            ExtractResult extracted,
            boolean autoPolish,
            boolean forceRecognize) {
        RecognitionCompletion c = completeRecognition(attachmentId, fileName, extracted, autoPolish);
        String hash = resolveContentHash(contentHash, c.recognition());

        AttachmentRecord record = AttachmentRecord.builder()
                .attachmentId(attachmentId)
                .fileName(fileName)
                .contentType(contentType)
                .storageKey(storageKey)
                .contentHash(hash)
                .extractStatus(extracted.getStatus())
                .polishedText(blankToNull(c.finalText()))
                .message(c.message())
                .organizedText(blankToNull(c.organizedText()))
                .organizeStatus(c.organizeStatus())
                .organizeMode(c.organizeMode())
                .organizeChunkCount(c.organizeChunkCount())
                .digestStrategy(c.recognition() == null ? null : c.recognition().getDigestStrategy())
                .digestPriorityPageCount(
                        c.recognition() == null ? null : c.recognition().getDigestPriorityPageCount())
                .digestIndexPageCount(
                        c.recognition() == null ? null : c.recognition().getDigestIndexPageCount())
                .recognition(c.recognition())
                .recognizeDonePages(c.pageTotal())
                .recognizeTotalPages(c.pageTotal())
                .pagePreviewUrls(c.recognition() == null ? null : c.recognition().getPagePreviewUrls())
                .build();
        store.put(attachmentId, record);
        persistMeta(record);
        ingestP01(record, c.recognition());
        ensureReviewTasks(attachmentId, c.recognition());
        publishOcrArtifact(record, c.recognition(), forceRecognize);

        log.info(
                "附件已处理 attachmentId={}, fileName={}, status={}, autoPolish={}, truncated={}, hasText={}, unreadable={}, organize={}, storageKey={}",
                attachmentId,
                fileName,
                extracted.getStatus(),
                autoPolish,
                c.truncated(),
                StringUtils.hasText(c.finalText()),
                c.unreadablePages() == null ? 0 : c.unreadablePages().size(),
                c.organizeStatus(),
                storageKey);

        return toUploadRes(
                record, extracted.getStatus().getCode(), c.truncated(), c.pageTotal(), c.unreadablePages());
    }

    private RecognitionResult applyPagePreviews(String attachmentId, RecognitionResult recognition) {
        if (recognition == null || pagePreviewUploader == null) {
            return recognition;
        }
        try {
            return pagePreviewUploader.attachPreviews(attachmentId, recognition);
        } catch (Exception e) {
            log.warn("页预览处理跳过 attachmentId={}, message={}", attachmentId, e.getMessage());
            return recognition;
        }
    }

    private void runRecognizeAsync(
            String attachmentId, byte[] bytes, String fileName, String contentType, boolean forceRecognize) {
        try {
            throwIfAnalysisCancelled(attachmentId);
            ExtractResult extracted = documentTextExtractor.extract(
                    bytes,
                    fileName,
                    contentType,
                    (done, total) -> { throwIfAnalysisCancelled(attachmentId); updateRecognizeProgress(attachmentId, done, total); },
                    forceRecognize);

            throwIfAnalysisCancelled(attachmentId);

            RecognitionCompletion c = completeRecognition(attachmentId, fileName, extracted, false);
            // 先发布 OCR 工件，再对外暴露 extractStatus=OK / polishedText。
            // 否则客户端可能在 MaterialCatalog 尚无 artifactRevision 时确认，
            // 写入空的 source_pipeline_version，STEP1_NEXT 会报 OCR_NOT_CONFIRMED。
            store.computeIfPresent(attachmentId, (id, rec) -> {
                rec.setRecognition(c.recognition());
                if (c.recognition() != null && StringUtils.hasText(c.recognition().getContentHash())) {
                    rec.setContentHash(c.recognition().getContentHash());
                }
                rec.setDigestStrategy(c.recognition() == null ? null : c.recognition().getDigestStrategy());
                rec.setDigestPriorityPageCount(
                        c.recognition() == null ? null : c.recognition().getDigestPriorityPageCount());
                rec.setDigestIndexPageCount(
                        c.recognition() == null ? null : c.recognition().getDigestIndexPageCount());
                rec.setRecognizeDonePages(c.pageTotal() == null ? rec.getRecognizeDonePages() : c.pageTotal());
                rec.setRecognizeTotalPages(
                        c.pageTotal() == null ? rec.getRecognizeTotalPages() : c.pageTotal());
                rec.setPagePreviewUrls(
                        c.recognition() == null ? null : c.recognition().getPagePreviewUrls());
                publishOcrArtifact(rec, c.recognition(), forceRecognize);
                return rec;
            });

            store.computeIfPresent(attachmentId, (id, rec) -> {
                rec.setExtractStatus(extracted.getStatus());
                rec.setPolishedText(blankToNull(c.finalText()));
                rec.setMessage(c.message());
                rec.setOrganizedText(blankToNull(c.organizedText()));
                rec.setOrganizeStatus(c.organizeStatus());
                rec.setOrganizeMode(c.organizeMode());
                rec.setOrganizeChunkCount(c.organizeChunkCount());
                persistMeta(rec);
                return rec;
            });

            log.info(
                    "异步识别完成 attachmentId={}, status={}, organize={}",
                    attachmentId,
                    extracted.getStatus(),
                    c.organizeStatus());
            store.computeIfPresent(attachmentId, (id, rec) -> {
                ingestP01(rec, c.recognition());
                return rec;
            });
            ensureReviewTasks(attachmentId, c.recognition());
            progressPersistAtMs.remove(attachmentId);
        } catch (java.util.concurrent.CancellationException e) {
            markAnalysisCancelled(attachmentId);
        } catch (Exception e) {
            log.warn("异步识别失败 attachmentId={}, message={}", attachmentId, e.getMessage());
            store.computeIfPresent(attachmentId, (id, rec) -> {
                rec.setExtractStatus(AttachmentExtractStatusEnum.FAILED);
                rec.setMessage("识别失败：" + e.getMessage());
                persistMeta(rec);
                return rec;
            });
        }
    }

    private void updateRecognizeProgress(String attachmentId, int done, int total) {
        store.computeIfPresent(attachmentId, (id, rec) -> {
            rec.setRecognizeDonePages(done);
            rec.setRecognizeTotalPages(total);
            rec.setMessage("识别进行中 " + done + "/" + total + " 页…");
            if (shouldPersistProgress(id)) {
                persistMeta(rec);
            }
            return rec;
        });
    }

    private boolean shouldPersistProgress(String attachmentId) {
        long now = System.currentTimeMillis();
        long interval = Math.max(250L, ocrProperties.getRecognizeProgressPersistIntervalMs());
        Long recorded = progressPersistAtMs.compute(attachmentId,
                (id, previous) -> previous == null || now - previous >= interval ? now : previous);
        return recorded != null && recorded == now;
    }

    /**
     * 同步/异步共用：摘录、润色、页预览、整理决策。
     */
    private RecognitionCompletion completeRecognition(
            String attachmentId, String fileName, ExtractResult extracted, boolean autoPolish) {
        String fullText = extracted.getText();
        // 证据主正文必须按文件、页码完整回填；不能以连续正文、摘要或模型整理稿替代。
        if (!autoPolish && extracted.getRecognition() != null) {
            String complete = RecognitionDisplayText.fullDocument(fileName, extracted.getRecognition());
            if (StringUtils.hasText(complete)) {
                fullText = complete;
            }
        }
        // 起草路径仍受摘要预算约束；证据上传路径保存全部 OCR 正文，供输入框完整展示和人工核验。
        boolean truncated = autoPolish && StringUtils.hasText(fullText) && fullText.length() > EXCERPT_PER_FILE_MAX;
        String excerpt = autoPolish ? truncate(fullText, EXCERPT_PER_FILE_MAX) : fullText;

        String finalText = null;
        String polishHint = null;
        if (extracted.getStatus() == AttachmentExtractStatusEnum.OK && StringUtils.hasText(excerpt)) {
            if (autoPolish) {
                String polished = tryPolishExcerpt(fileName, excerpt);
                if (StringUtils.hasText(polished)) {
                    finalText = polished;
                } else {
                    finalText = excerpt;
                    polishHint = "自动润色未成功，已返回识别文本，可在输入框继续编辑后使用「问题润色」。";
                }
            } else {
                finalText = excerpt;
            }
        }

        List<Integer> unreadablePages = extracted.getRecognition() != null
                ? extracted.getRecognition().getUnreadablePages()
                : null;
        Integer pageTotal = extracted.getRecognition() != null
                ? extracted.getRecognition().getPageTotal()
                : null;

        List<String> tips = buildTips(fileName, extracted, truncated, unreadablePages, polishHint);

        // 上传阶段只做 OCR：律师确认后才创建新页段事实任务。
        String organizeStatus = autoPolish ? "SKIPPED" : "WAITING_CONFIRMATION";
        String organizeMode = null;
        Integer organizeChunkCount = null;
        RecognitionResult recognition = applyPagePreviews(attachmentId, extracted.getRecognition());

        String message = tips.isEmpty() ? null : String.join(" ", tips);
        return new RecognitionCompletion(
                finalText,
                message,
                recognition,
                null,
                organizeStatus,
                organizeMode,
                organizeChunkCount,
                truncated,
                pageTotal,
                unreadablePages,
                false);
    }

    private record RecognitionCompletion(
            String finalText,
            String message,
            RecognitionResult recognition,
            String organizedText,
            String organizeStatus,
            String organizeMode,
            Integer organizeChunkCount,
            boolean truncated,
            Integer pageTotal,
            List<Integer> unreadablePages,
            boolean kickOrganize) {}

    private static List<String> buildTips(
            String fileName,
            ExtractResult extracted,
            boolean truncated,
            List<Integer> unreadablePages,
            String polishHint) {
        // 卡片仅展示异常页及原因；程序截断 / 缓存复用不下发
        List<String> tips = new ArrayList<>();
        List<String> fromRec = extracted.getRecognition() != null
                ? RecognitionUserWarnings.fromJoinedOrList(
                        extracted.getMessage(), extracted.getRecognition().getWarnings())
                : RecognitionUserWarnings.fromJoinedOrList(extracted.getMessage(), null);
        if (!fromRec.isEmpty()) {
            tips.add(String.join(" ", fromRec));
        } else if (unreadablePages != null && !unreadablePages.isEmpty()) {
            tips.add("【异常页】第 " + unreadablePages.stream()
                    .map(String::valueOf)
                    .reduce((a, b) -> a + "、" + b)
                    .orElse("")
                    + " 页为空或未能识别出有效文字，已排除出识别正文；请打开原件核对或手动补充。系统未编造这些页的内容。");
        }
        if (extracted.getStatus() == AttachmentExtractStatusEnum.FAILED && tips.isEmpty()) {
            tips.add("未能识别出可用文字，请查看原件或手动补充要点。");
        }
        if (StringUtils.hasText(polishHint)) {
            tips.add(polishHint);
        }
        return tips;
    }

    private static boolean isPdfOrImage(String fileName, String contentType) {
        String name = fileName == null ? "" : fileName.toLowerCase();
        String ct = contentType == null ? "" : contentType.toLowerCase();
        if (ct.contains("pdf") || name.endsWith(".pdf")) {
            return true;
        }
        if (ct.startsWith("image/")) {
            return true;
        }
        return name.endsWith(".png")
                || name.endsWith(".jpg")
                || name.endsWith(".jpeg")
                || name.endsWith(".webp")
                || name.endsWith(".bmp")
                || name.endsWith(".gif")
                || name.endsWith(".tif")
                || name.endsWith(".tiff");
    }

    private AttachmentUploadRes toUploadRes(
            AttachmentRecord record,
            Integer extractStatusCode,
            Boolean truncated,
            Integer pageTotal,
            List<Integer> unreadablePages) {
        String effective=effectiveText(record);
        boolean userConfirmed=StringUtils.hasText(record.getUserConfirmedText());
        String digestPreview = record.getRecognition() == null
                ? null
                : blankToNull(RecognitionDisplayText.digestPreview(record.getRecognition()));
        AttachmentUploadRes res = AttachmentUploadRes.builder()
                .attachmentId(record.getAttachmentId())
                .fileName(record.getFileName())
                .contentType(record.getContentType())
                .extractStatus(extractStatusCode)
                .polishedText(effective)
                .digest(digestPreview)
                .truncated(truncated)
                .message(record.getMessage())
                .pageTotal(pageTotal)
                .unreadablePages(unreadablePages)
                // 上下文整理稿与确认原文分离：polishedText=律师确认原文，organizedText=供 P03 使用的整理稿。
                .organizedText(record.getOrganizedText())
                .organizeStatus(record.getOrganizeStatus())
                .digestStrategy(record.getDigestStrategy())
                .digestPriorityPageCount(record.getDigestPriorityPageCount())
                .digestIndexPageCount(record.getDigestIndexPageCount())
                .organizeMode(record.getOrganizeMode())
                .organizeChunkCount(record.getOrganizeChunkCount())
                .recognizeDonePages(record.getRecognizeDonePages())
                .recognizeTotalPages(record.getRecognizeTotalPages())
                .pagePreviewUrls(record.getPagePreviewUrls())
                .ocrElapsedMs(record.getRecognition() == null ? null : record.getRecognition().getOcrElapsedMs())
                .ocrCacheHit(record.getRecognition() == null ? null : record.getRecognition().getOcrCacheHit())
                .materialCardCacheHit(record.getMaterialCardCacheHit())
                .organizeVersion(record.getOrganizeVersion())
                // 从整理稿/digest 组装只读 Sync 包预览，便于前端确认与脚本组 packs
                .syncPackPreview(buildSyncPackPreview(record, effective))
                .parseStatus(record.getUserConfirmedText() == null ? "PARSED" : "FILE_CONFIRMED")
                .canContinue(true)
                .build();
        attachP01Report(res, record);
        return res;
    }

    private void attachP01Report(AttachmentUploadRes res, AttachmentRecord record) {
        if (res == null || record == null || materialConfirmationService == null) {
            return;
        }
        ingestP01(record, record.getRecognition());
        var report = materialConfirmationService.buildParseReport(
                record.getAttachmentId(),
                record.getFileName(),
                res.getParseStatus());
        var snap = materialConfirmationService.snapshot(record.getAttachmentId(), record.getOrganizeVersion());
        res.setPageSummary(AttachmentUploadRes.PageSummary.builder()
                .total(report.pageSummary().total())
                .readable(report.pageSummary().readable())
                .lowQuality(report.pageSummary().lowQuality())
                .unreadable(report.pageSummary().unreadable())
                .duplicate(report.pageSummary().duplicate())
                .build());
        res.setQualityScore(report.qualityScore());
        res.setFieldCandidates(java.util.List.of());
        res.setReviewTasks(report.reviewTasks());
        res.setCanContinue(Boolean.TRUE);
        res.setAnalysisReadiness(snap.analysisReadiness());
        res.setQuality(report.quality());
        res.setRiskSummary(snap.riskSummary());
        res.setFileConfirmStatus(snap.fileStatus() == null ? res.getParseStatus() : snap.fileStatus().name());
    }

    private com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack buildSyncPackPreview(
            AttachmentRecord record, String effective) {
        // 案情分析不再消费旧 organized_text / fact_pack_json。确认稿对应的页段事实是唯一输入，
        // P03/P04-P11 通过 factId 回取最小引文，避免 OCR 全文或材料卡摘要回退。
        if (StringUtils.hasText(record.getUserConfirmedText()) && StringUtils.hasText(record.getOrganizeVersion())) {
            String coverage = largeMaterialRuntimeRepository.coverageStatus(
                    record.getAttachmentId(), record.getOrganizeVersion());
            java.util.Map<String, Object> coverageMeta = largeMaterialRuntimeRepository.coverageMeta(
                    record.getAttachmentId(), record.getOrganizeVersion());
            String facts = largeMaterialRuntimeRepository.factPackJson(
                    record.getAttachmentId(), record.getOrganizeVersion());
            var pack = new com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack();
            pack.setAttachmentId(record.getAttachmentId());
            pack.setFileName(record.getFileName());
            pack.setBody("【" + (StringUtils.hasText(record.getFileName()) ? record.getFileName() : "附件")
                    + "】页段原子事实已持久化；后续节点仅按 factId 精确取证。");
            pack.setBodyChars(pack.getBody().length());
            pack.setDigestChars(0);
            pack.setOrganizedChars(0);
            pack.setSource("PAGE_FACTS");
            java.util.List<String> qualityWarnings = readQualityWarnings(coverageMeta);
            boolean needsReview = qualityWarnings.contains("RECTIFICATION_RISK_NOT_EXTRACTED");
            pack.setQuality(needsReview || "EXTRACTED_WITH_WARNING".equals(coverage) ? "DEGRADED" : "OK");
            pack.setMaterialCardVersion(record.getOrganizeVersion());
            pack.setMaterialCardCacheHit(Boolean.FALSE);
            pack.setFactPackJson(facts);
            pack.setQualityWarnings(qualityWarnings);
            pack.setMaterialCardStatus(needsReview ? "EXTRACTED_WITH_WARNING" : (coverage == null ? "PENDING" : coverage));
            return pack;
        }
        var pack = new com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack();
        pack.setAttachmentId(record.getAttachmentId());
        pack.setFileName(record.getFileName());
        pack.setSource("PAGE_FACTS");
        pack.setQuality("FAILED");
        pack.setMaterialCardStatus("NOT_CONFIRMED");
        return pack;
    }

    @SuppressWarnings("unchecked")
    private static java.util.List<String> readQualityWarnings(java.util.Map<String, Object> coverageMeta) {
        if (coverageMeta == null || coverageMeta.isEmpty()) {
            return java.util.List.of();
        }
        Object warnings = coverageMeta.get("qualityWarnings");
        if (warnings instanceof java.util.List<?> list) {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        return java.util.List.of();
    }

    @Override
    public AttachmentUploadRes organizeStatus(String attachmentId) {
        AttachmentRecord rec = find(attachmentId).orElse(null);
        if (rec == null) {
            throw new IllegalArgumentException("附件不存在或已失效：" + attachmentId);
        }
        Integer pageTotal = rec.getRecognition() == null ? null : rec.getRecognition().getPageTotal();
        List<Integer> unreadable = rec.getRecognition() == null
                ? null
                : rec.getRecognition().getUnreadablePages();
        return toUploadRes(
                rec,
                rec.getExtractStatus() == null ? null : rec.getExtractStatus().getCode(),
                null,
                pageTotal,
                unreadable);
    }

    @Override
    public com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack rebuildSyncPack(String attachmentId) {
        AttachmentRecord record = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + attachmentId));
        String effective = StringUtils.hasText(record.getUserConfirmedText()) ? record.getUserConfirmedText() : record.getPolishedText();
        var pack = buildSyncPackPreview(record, effective);
        // 后台重建不能丢失人工确认语义，否则 Controller 会将最新卡误判为未确认来源。
        if (StringUtils.hasText(record.getUserConfirmedText())) pack.setSource("CONFIRMED_CONTEXT");
        return pack;
    }

    @Override
    public AttachmentUploadRes confirmForAnalysis(String sessionId, String attachmentId, String confirmedText, String reviewerId) {
        return confirmForAnalysis(sessionId, attachmentId, confirmedText, reviewerId, null);
    }

    @Override
    public AttachmentUploadRes confirmForAnalysis(
            String sessionId, String attachmentId, String confirmedText, String reviewerId, String actionId) {
        AttachmentRecord rec = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + attachmentId));
        if (!StringUtils.hasText(confirmedText)) {
            throw new IllegalArgumentException("确认稿不能为空");
        }
        requireUnreadablePagesSupplemented(rec, confirmedText);
        String normalizedConfirmedText = confirmedText.trim();
        // 用户重新确认表示该附件再次进入本会话，可以重新执行整理。
        analysisCancelledAttachments.remove(attachmentId);
        String organizeInputHash = MaterialRecognitionService.sha256Hex(
                normalizedConfirmedText.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String organizeVersion = com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeService
                .materialVersion(rec.getFileName(), normalizedConfirmedText);
        // 同一确认版本的重复点击：进行中/已成功只读状态；清理后的 CANCELLED 或失败允许同文重投。
        if (normalizedConfirmedText.equals(blankToNull(rec.getUserConfirmedText()))) {
            String st = rec.getOrganizeStatus();
            boolean retrySameText = "CANCELLED".equals(st) || "FAILED".equals(st);
            boolean sameCardVersion = organizeInputHash.equals(rec.getOrganizeInputHash())
                    && organizeVersion.equals(rec.getOrganizeVersion());
            if (!retrySameText && sameCardVersion) {
                rec.setMaterialCardCacheHit(true);
                persistMeta(rec);
                publishConfirmation(sessionId, rec, normalizedConfirmedText, reviewerId);
                adoptRecognizedMaterialFacts(rec, organizeVersion, reviewerId);
                log.info("案情分析 [附件确认] 材料卡缓存命中 attachmentId={} status={} version={}", attachmentId, st, organizeVersion);
                return toUploadRes(rec, rec.getExtractStatus().getCode(), false,
                        rec.getRecognition() == null ? null : rec.getRecognition().getPageTotal(),
                        rec.getRecognition() == null ? null : rec.getRecognition().getUnreadablePages());
            }
            log.info("案情分析 [附件确认] 材料卡失效或重试 attachmentId={} prevStatus={} oldVersion={} newVersion={}",
                    attachmentId, st, rec.getOrganizeVersion(), organizeVersion);
        }
        log.info("案情分析 [附件确认] 输入 attachmentId={} fileName={} reviewer={} chars={} sha256={} preview={}",
                attachmentId, rec.getFileName(), reviewerId, confirmedText.length(),
                MaterialRecognitionService.sha256Hex(confirmedText.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                previewForLog(confirmedText));
        if (revisionService != null) {
            String pipelineVersion = requirePublishedArtifactRevision(rec);
            var revision = revisionService.save(
                    attachmentId, confirmedText.trim(), reviewerId, pipelineVersion, actionId);
            rec.setUserConfirmedText(revision.getConfirmedText());
            rec.setUserRevisionNo(revision.getRevisionNo());
        } else {
            rec.setUserConfirmedText(confirmedText.trim());
        }
        // 确认稿是后续案情分析的唯一文本来源。旧“上下文整理稿/材料卡”不再参与案情分析；
        // 只建立可恢复页段并异步提取 factId 原子事实。
        rec.setOrganizedText(null);
        rec.setFactPackJson(null);
        rec.setOrganizeStatus("PENDING");
        rec.setOrganizeMode("CONFIRMED");
        rec.setOrganizeChunkCount(0);
        rec.setOrganizeInputHash(organizeInputHash);
        rec.setOrganizeVersion(organizeVersion);
        rec.setMaterialCardCacheHit(false);
        rec.setMessage("原文已确认，正在提取页段原子事实…");
        // 先持久化页段，再异步提取。服务重启后可从页段任务恢复，不能只依赖 JVM 中的 confirmedText。
        largeMaterialRuntimeService.prepareConfirmedMaterial(
                rec.getAttachmentId(), organizeVersion, rec.getUserConfirmedText());
        persistMeta(rec);
        publishConfirmation(sessionId, rec, normalizedConfirmedText, reviewerId);
        adoptRecognizedMaterialFacts(rec, organizeVersion, reviewerId);
        enqueueConfirmedPageFacts(sessionId, rec, reviewerId, organizeInputHash, organizeVersion);
        return toUploadRes(rec, rec.getExtractStatus().getCode(), false,
                rec.getRecognition() == null ? null : rec.getRecognition().getPageTotal(),
                rec.getRecognition() == null ? null : rec.getRecognition().getUnreadablePages());
    }

    @Override
    public AttachmentUploadRes confirmForAnalysis(
            String sessionId,
            String attachmentId,
            String confirmedText,
            String reviewerId,
            String fileRelevance,
            String materialVersion) {
        if ("EXCLUDED".equalsIgnoreCase(fileRelevance)) {
            AttachmentRecord rec = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + attachmentId));
            String version = StringUtils.hasText(materialVersion) ? materialVersion : rec.getOrganizeVersion();
            if (!StringUtils.hasText(version)) {
                version = "excluded";
            }
            materialConfirmationService.confirmFile(
                    attachmentId,
                    version,
                    com.moonligh.caseanalysis.service.p01p02.FileRelevance.EXCLUDED,
                    reviewerId,
                    confirmedText);
            rec.setMessage("已标记为不属本案，不参与分析");
            persistMeta(rec);
            return toUploadRes(rec, rec.getExtractStatus() == null ? null : rec.getExtractStatus().getCode(),
                    false,
                    rec.getRecognition() == null ? rec.getRecognizeTotalPages() : rec.getRecognition().getPageTotal(),
                    rec.getRecognition() == null ? null : rec.getRecognition().getUnreadablePages());
        }
        return confirmForAnalysis(sessionId, attachmentId, confirmedText, reviewerId);
    }

    @Override
    public AttachmentUploadRes p01Report(String attachmentId) {
        AttachmentRecord rec = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + attachmentId));
        return toUploadRes(rec, rec.getExtractStatus() == null ? null : rec.getExtractStatus().getCode(),
                false,
                rec.getRecognition() == null ? rec.getRecognizeTotalPages() : rec.getRecognition().getPageTotal(),
                rec.getRecognition() == null ? null : rec.getRecognition().getUnreadablePages());
    }

    @Override
    public com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate decideField(
            String attachmentId,
            String materialVersion,
            String candidateId,
            String action,
            String correctedValue,
            String reason,
            String reviewerId) {
        AttachmentRecord rec = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + attachmentId));
        ingestP01(rec, rec.getRecognition());
        return materialConfirmationService.decideField(
                attachmentId,
                resolveMaterialVersion(materialVersion, rec),
                candidateId,
                com.moonligh.caseanalysis.service.p01p02.FieldConfirmAction.valueOf(action),
                correctedValue,
                reason,
                reviewerId);
    }

    @Override
    public java.util.List<com.moonligh.caseanalysis.service.p01p02.SupportedMaterialFact> confirmMaterialFacts(
            String attachmentId,
            String materialVersion,
            java.util.List<String> candidateIds,
            String reviewerId) {
        AttachmentRecord rec = find(attachmentId).orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + attachmentId));
        ingestP01(rec, rec.getRecognition());
        return materialConfirmationService.confirmMaterialFacts(
                attachmentId, resolveMaterialVersion(materialVersion, rec), candidateIds, reviewerId);
    }

    private void adoptRecognizedMaterialFacts(AttachmentRecord rec, String organizeVersion, String reviewerId) {
        if (rec == null || materialConfirmationService == null) {
            return;
        }
        ingestP01(rec, rec.getRecognition());
        materialConfirmationService.confirmFile(
                rec.getAttachmentId(),
                organizeVersion,
                com.moonligh.caseanalysis.service.p01p02.FileRelevance.RELATED,
                reviewerId,
                rec.getUserConfirmedText());
        java.util.List<String> ids = materialConfirmationService.candidates(rec.getAttachmentId()).stream()
                .filter(c -> c.getCandidateStatus() == com.moonligh.caseanalysis.service.p01p02.FieldCandidateStatus.FIELD_CONFIRMED
                        || c.getCandidateStatus() == com.moonligh.caseanalysis.service.p01p02.FieldCandidateStatus.USER_CORRECTED)
                .map(com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate::getCandidateId)
                .toList();
        if (!ids.isEmpty()) {
            materialConfirmationService.confirmMaterialFacts(rec.getAttachmentId(), organizeVersion, ids, reviewerId);
        }
    }

    private static String resolveMaterialVersion(String materialVersion, AttachmentRecord rec) {
        if (StringUtils.hasText(materialVersion)) {
            return materialVersion;
        }
        if (rec != null && StringUtils.hasText(rec.getOrganizeVersion())) {
            return rec.getOrganizeVersion();
        }
        return "";
    }

    private String requirePublishedArtifactRevision(AttachmentRecord rec) {
        if (rec != null && rec.getRecognition() != null) {
            publishOcrArtifact(rec, rec.getRecognition(), false);
        }
        String revision = currentArtifactRevision(rec == null ? null : rec.getAttachmentId());
        if (!StringUtils.hasText(revision)) {
            throw new IllegalStateException(
                    "OCR 工件尚未就绪，无法绑定确认稿：" + (rec == null ? "" : rec.getAttachmentId()));
        }
        return revision;
    }

    private String currentArtifactRevision(String attachmentId) {
        try {
            var artifact = materialService.getLatestArtifact(attachmentId);
            return artifact == null ? null : artifact.artifactRevision();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    void ingestP01(AttachmentRecord rec, RecognitionResult recognition) {
        if (rec == null || recognition == null || materialConfirmationService == null) {
            return;
        }
        if (!materialConfirmationService.pageQualities(rec.getAttachmentId()).isEmpty()) {
            return;
        }
        var extracted = p01ExtractionService.extract(
                null, rec.getAttachmentId(), rec.getFileName(), recognition.getPages());
        materialConfirmationService.replacePageQualities(rec.getAttachmentId(), extracted.pageQualities());
    }

    private void enqueueConfirmedPageFacts(
            String sessionId, AttachmentRecord rec, String reviewerId, String organizeInputHash, String organizeVersion) {
        if (rec == null || !StringUtils.hasText(rec.getAttachmentId()) || !StringUtils.hasText(rec.getUserConfirmedText())) {
            return;
        }
        final String id = rec.getAttachmentId();
        if (organizeInFlight.putIfAbsent(id, Boolean.TRUE) != null) {
            return;
        }
        final String fileName = rec.getFileName();
        final String text = rec.getUserConfirmedText();
        final String sid = sessionId;
        final String reviewer = reviewerId;
        log.info(
                "案情分析 [页段事实] 入队 attachmentId={} fileName={} chars={} availableSlots={}",
                id,
                fileName,
                text == null ? 0 : text.length(),
                organizeAttachmentSlots == null ? -1 : organizeAttachmentSlots.availablePermits());
        organizePool.execute(() -> LlmUsageScope.runWith(attributionForAttachment(id), () -> {
            long started = System.currentTimeMillis();
            try {
                throwIfAnalysisCancelled(id);
                // 新链路 map 只读取已持久化的确认稿页段；重复调用覆盖同 segment 的事实，天然幂等。
                largeMaterialRuntimeService.mapConfirmedMaterial(id, organizeVersion, fileName);
                throwIfAnalysisCancelled(id);
                store.computeIfPresent(id, (key, current) -> {
                    current.setOrganizeStatus("OK");
                    current.setOrganizeMode("PAGE_FACTS");
                    current.setOrganizeChunkCount(null);
                    current.setOrganizeInputHash(organizeInputHash);
                    current.setOrganizeVersion(organizeVersion);
                    current.setOrganizedText(null);
                    current.setFactPackJson(null);
                    current.setMessage("页段原子事实提取完成，可进入案情梳理。");
                    persistMeta(current);
                    return current;
                });
                log.info("案情分析 [页段事实] 完成 attachmentId={} elapsedMs={}", id,
                        System.currentTimeMillis() - started);
                MaterialConfirmEvalPort eval = materialConfirmEvalPort.getIfAvailable();
                if (eval != null) {
                    eval.reportComplete(sid, id, fileName, reviewer, organizeVersion);
                }
            } catch (java.util.concurrent.CancellationException e) {
                markAnalysisCancelled(id);
            } catch (Exception e) {
                log.warn("案情分析 [页段事实] 失败 attachmentId={} elapsedMs={} error={}", id,
                        System.currentTimeMillis() - started, e.getMessage());
                store.computeIfPresent(id, (key, current) -> {
                    current.setOrganizeStatus("FAILED");
                    current.setMessage("页段原子事实提取失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
                    persistMeta(current);
                    return current;
                });
                MaterialConfirmEvalPort eval = materialConfirmEvalPort.getIfAvailable();
                if (eval != null) {
                    eval.reportFailed(
                            sid,
                            id,
                            fileName,
                            reviewer,
                            e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()));
                }
            } finally {
                organizeInFlight.remove(id);
            }
        }));
    }

    private void throwIfAnalysisCancelled(String attachmentId) {
        if (attachmentId != null && analysisCancelledAttachments.containsKey(attachmentId)) {
            throw new java.util.concurrent.CancellationException("附件已从当前会话移除");
        }
    }

    private void markAnalysisCancelled(String attachmentId) {
        store.computeIfPresent(attachmentId, (id, rec) -> {
            rec.setOrganizeStatus("CANCELLED");
            rec.setMessage("已从当前案情分析会话移除，任务已取消");
            persistMeta(rec);
            return rec;
        });
        log.info("案情分析附件任务已取消 attachmentId={}", attachmentId);
    }

    private AttachmentRecord loadMetaQuietly(String attachmentId) {
        if (attachmentMetaStore == null || !StringUtils.hasText(attachmentId)) {
            return null;
        }
        try {
            var loaded = attachmentMetaStore.findMeta(attachmentId);
            return loaded == null ? null : loaded.orElse(null);
        } catch (Exception e) {
            log.warn("读取附件元数据失败 attachmentId={}, message={}", attachmentId, e.getMessage());
            return null;
        }
    }

    /**
     * 按附件 ID 查询内存中的元数据。
     */
    @Override
    public Optional<AttachmentRecord> find(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) {
            return Optional.empty();
        }
        String id = attachmentId.trim();
        AttachmentRecord rec = store.get(id);
        if (rec == null) {
            rec = attachmentMetaStore.findMeta(id).orElse(null);
            if (rec != null) {
                store.put(id, rec);
            }
        }
        if (rec == null) {
            return Optional.empty();
        }
        // OCR 进行中只读内存进度，避免前端轮询重复查识别缓存与反序列化大结果。
        if (rec.getExtractStatus() == AttachmentExtractStatusEnum.OCR_PENDING) {
            return Optional.of(rec);
        }
        AttachmentRecognitionHydrator.hydrate(rec, recognitionCache);
        if(revisionService!=null){
            try{
                var revision=revisionService.current(id).orElse(null);
                if(revision!=null){rec.setUserConfirmedText(revision.getConfirmedText());rec.setUserRevisionNo(revision.getRevisionNo());}
            }catch(Exception e){log.warn("读取用户确认稿失败 attachmentId={}, message={}",id,e.getMessage());}
        }
        return Optional.of(rec);
    }

    private void persistMeta(AttachmentRecord record) {
        AttachmentMetadataPersistence.save(attachmentMetaStore, record);
    }

    /**
     * 按附件 ID 列表拼出起草用的「附件摘录」文本块。
     * <p>
     * 使用上传后保存的最终正文（润色稿）；只收录解析成功（OK）且有正文的附件。
     * 单文件、合计均有长度上限，超长截断。无可用正文时返回空串。
     *
     * @param attachmentIds 附件 ID 列表（上传接口返回的 attachmentId）
     * @return 形如「【附件摘录】\n【附件：文件名】\n正文…」的文本；无可摘录内容时为 ""
     */
    @Override
    public String buildExcerptBlock(List<String> attachmentIds) {
        // 无 ID：不拼摘录
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return "";
        }
        // 累积摘录正文
        StringBuilder sb = new StringBuilder();
        // 剩余可用总字数
        int remain = EXCERPT_TOTAL_MAX;
        // 按请求顺序逐个附件拼接
        for (String id : attachmentIds) {
            // 总配额用尽：停止后续附件
            if (remain <= 0) {
                break;
            }
            AttachmentRecord rec = find(id).orElse(null);
            // 找不到、未解析成功、或无正文：跳过
            if (rec == null
                    || rec.getExtractStatus() != AttachmentExtractStatusEnum.OK
                    || !StringUtils.hasText(effectiveText(rec))) {
                continue;
            }
            // 单文件再截断，且不超过剩余总配额
            boolean userConfirmed=StringUtils.hasText(rec.getUserConfirmedText());
            String body = truncate(effectiveText(rec).trim(), Math.min(EXCERPT_PER_FILE_MAX, remain));
            if (!userConfirmed && rec.getRecognition() != null && ocrProperties.isChunkIndexEnabled()) {
                String q = rec.getRecognition() == null ? "" : rec.getRecognition().getDigest();
                if (!StringUtils.hasText(q)) {
                    q = body.length() > 200 ? body.substring(0, 200) : body;
                }
                var hits = MaterialChunkIndexer.retrieveComplementary(
                        rec.getRecognition(),
                        body,
                        q,
                        ocrProperties.getChunkRetrieveTopK(),
                        ocrProperties);
                int appendBudget = Math.min(ocrProperties.getChunkAppendMaxChars(), Math.max(80, remain - body.length()));
                body = MaterialChunkIndexer.appendRetrieved(body, hits, appendBudget);
                body = truncate(body, Math.min(EXCERPT_PER_FILE_MAX, remain));
            }
            if (!userConfirmed && rec.getRecognition() != null && ocrProperties.isElementConsumeEnabled()) {
                int elBudget = Math.min(
                        ocrProperties.getElementAppendMaxChars(), Math.max(80, remain - body.length()));
                body = MaterialElementConsumer.appendMissing(
                        body, rec.getRecognition(), elBudget, ocrProperties);
                body = truncate(body, Math.min(EXCERPT_PER_FILE_MAX, remain));
            }
            // 截断后仍空：跳过
            if (!StringUtils.hasText(body)) {
                continue;
            }
            // 多附件之间空一行
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            // 润色稿已自带【附件：】标题则不再包一层
            if (body.startsWith("【附件：")) {
                sb.append(body);
            } else {
                sb.append("【附件：").append(rec.getFileName()).append("】\n").append(body);
            }
            // 按当前长度回算剩余配额
            remain = EXCERPT_TOTAL_MAX - sb.length();
        }
        // 全部跳过：返回空串
        if (sb.length() == 0) {
            return "";
        }
        // 加上总标题，供案情合并时识别
        return "【附件摘录】\n" + sb;
    }

    @Override
    public List<com.moonligh.caseanalysis.infra.docparse.MaterialChunk> retrieveChunks(
            String attachmentId, String query, Integer topK) {
        if (!StringUtils.hasText(attachmentId)) {
            return List.of();
        }
        AttachmentRecord rec = find(attachmentId.trim()).orElse(null);
        if (rec == null || rec.getRecognition() == null) {
            return List.of();
        }
        int k = topK == null ? ocrProperties.getChunkRetrieveTopK() : Math.max(1, topK);
        return MaterialChunkIndexer.retrieve(rec.getRecognition(), query, k, ocrProperties);
    }

    @Override
    public List<com.moonligh.caseanalysis.infra.docparse.PageElement> listElements(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) {
            return List.of();
        }
        AttachmentRecord rec = find(attachmentId.trim()).orElse(null);
        if (rec == null || rec.getRecognition() == null) {
            return List.of();
        }
        return MaterialElementConsumer.list(rec.getRecognition());
    }

    @Override
    public com.moonligh.caseanalysis.infra.docparse.PageElement getElement(String attachmentId, String elementId) {
        if (!StringUtils.hasText(attachmentId) || !StringUtils.hasText(elementId)) {
            return null;
        }
        AttachmentRecord rec = find(attachmentId.trim()).orElse(null);
        if (rec == null || rec.getRecognition() == null) {
            return null;
        }
        return MaterialElementConsumer.get(rec.getRecognition(), elementId);
    }

    /** 打开附件 scope 时保留当前线程已有 sessionId，避免 OCR/整理只落 attachment_id。 */
    private static LlmUsageAttribution attributionForAttachment(String attachmentId) {
        LlmUsageAttribution cur = LlmUsageScope.current();
        return LlmUsageAttribution.of(cur.sessionId(), attachmentId);
    }

    private static String resolveContentHash(String uploadedHash, RecognitionResult recognition) {
        if (recognition != null && StringUtils.hasText(recognition.getContentHash())) {
            return recognition.getContentHash();
        }
        return StringUtils.hasText(uploadedHash) ? uploadedHash : null;
    }

    private static String effectiveText(AttachmentRecord record){
        if(record==null)return null;
        if(StringUtils.hasText(record.getUserConfirmedText()))return record.getUserConfirmedText();
        return record.getPolishedText();
    }

    private void ensureReviewTasks(String attachmentId,RecognitionResult recognition){
        if(ocrReviewService==null||recognition==null)return;
        try{ocrReviewService.ensureAndList(attachmentId,recognition);}
        catch(Exception e){log.warn("自动生成 OCR 复核任务失败 attachmentId={}, message={}",attachmentId,e.getMessage());}
    }

    /** 失败页须重识别或由律师补录，不能把系统占位文案直接确认为证据。 */
    private void requireUnreadablePagesSupplemented(AttachmentRecord rec, String confirmedText) {
        RecognitionResult recognition = rec == null ? null : rec.getRecognition();
        List<Integer> unreadable = recognition == null ? null : recognition.getUnreadablePages();
        if (unreadable == null || unreadable.isEmpty()) return;
        String text = confirmedText == null ? "" : confirmedText;
        for (Integer pageNo : unreadable) {
            if (pageNo == null) continue;
            String marker = "第 " + pageNo + "/" + recognition.getPageTotal() + " 页】";
            int start = text.indexOf(marker);
            int end = start < 0 ? -1 : text.indexOf("【附件：", start + marker.length());
            String pageBody = start < 0 ? "" : text.substring(start + marker.length(), end < 0 ? text.length() : end)
                    .replace("【本页未识别出可用文字，请对照原件核对】", "").trim();
            if (start < 0 || pageBody.length() < Math.max(8, ocrProperties.getUnreadableMinChars())) {
                throw new IllegalArgumentException("第 " + pageNo + " 页识别失败：请先强制重新识别，或在确认稿中手动补录该页内容后再确认：" + rec.getFileName());
            }
        }
    }

    /**
     * 对 OCR 摘录做自动润色；失败返回 null，不阻断上传。
     *
     * @param fileName 文件名（用于拼【附件：】标题）
     * @param excerpt  截断后的识别文本
     * @return 润色正文，或 null
     */
    private String tryPolishExcerpt(String fileName, String excerpt) {
        AttachmentPolishPort polish = attachmentPolishPort.getIfAvailable();
        if (polish == null) {
            return null;
        }
        try {
            return polish.polishExcerpt(fileName, excerpt);
        } catch (Exception e) {
            log.warn("附件自动润色失败 fileName={}, message={}", fileName, e.getMessage());
            return null;
        }
    }

    /**
     * 通过 material + ObjectStoragePort 落存原件，不再直连 MinIO 客户端。
     */
    private AttachmentRef storeOriginal(String fileName, String contentType, byte[] bytes, String contentHash) {
        AttachmentRef initiated = materialAttachments.initiateUpload(
                new UploadCommand(fileName, contentType, bytes.length, contentHash));
        return materialAttachments.completeUpload(
                initiated.attachmentId(),
                UploadCompleteCommand.of(
                        new ByteArrayInputStream(bytes), bytes.length, contentType, contentHash));
    }

    private void publishOcrArtifact(AttachmentRecord record, RecognitionResult recognition, boolean forceRecognize) {
        if (record == null || recognition == null) {
            return;
        }
        try {
            adoptIntoMaterial(record);
            var artifact = ocrArtifactAssembler.fromRecognition(record.getAttachmentId(), "", recognition);
            RecognitionOptions options =
                    forceRecognize ? RecognitionOptions.forced(artifact) : RecognitionOptions.cached(artifact);
            materialService.recognize(record.getAttachmentId(), options);
        } catch (RuntimeException ex) {
            log.warn(
                    "材料 OCR revision 写入跳过 attachmentId={}, message={}",
                    record.getAttachmentId(),
                    ex.getMessage());
        }
    }

    private void publishConfirmation(
            String sessionId, AttachmentRecord record, String confirmedText, String reviewerId) {
        try {
            adoptIntoMaterial(record);
            if (StringUtils.hasText(sessionId)) {
                materialAttachments.bind(new AttachmentBindingCommand(
                        record.getAttachmentId(), "CASE_ANALYSIS", sessionId.trim()));
            }
            String confirmRevision = "confirm:" + record.getAttachmentId() + ":"
                    + (record.getUserRevisionNo() == null ? Instant.now().toEpochMilli() : record.getUserRevisionNo());
            materialService.confirm(
                    record.getAttachmentId(),
                    MaterialConfirmation.of(confirmedText, reviewerId, confirmRevision));
        } catch (RuntimeException ex) {
            log.warn(
                    "材料确认写入跳过 attachmentId={}, message={}",
                    record.getAttachmentId(),
                    ex.getMessage());
        }
    }

    private void adoptIntoMaterial(AttachmentRecord record) {
        materialAttachments.adopt(new AttachmentRef(
                record.getAttachmentId(),
                record.getFileName(),
                record.getContentType(),
                0L,
                record.getContentHash(),
                record.getStorageKey(),
                null,
                null,
                Instant.now()));
    }

    /**
     * 确认稿日志预览：压缩空白后最多 320 字。
     */
    private static String previewForLog(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= 320) {
            return t;
        }
        return t.substring(0, 320) + "…(" + t.length() + "字)";
    }

    /**
     * 将文本截断到 max 字符；超长末尾加省略号。
     */
    private static String truncate(String text, int max) {
        // null 视为空串
        if (text == null) {
            return "";
        }
        // 未超限原样返回
        if (text.length() <= max) {
            return text;
        }
        // 截断并标记还有后续内容
        return text.substring(0, max) + "…";
    }

    /**
     * 空白字符串转 null，非空白原样返回。
     */
    private static String blankToNull(String s) {
        return StringUtils.hasText(s) ? s : null;
    }
}
