package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import com.moonligh.caseanalysis.infra.ocr.DashScopeVisionOcrClient;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptContext;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.infra.ocr.OcrRequest;
import com.moonligh.caseanalysis.infra.ocr.PageOcrResult;
import com.moonligh.caseanalysis.infra.ocr.PageOcrEngine;
import com.moonligh.caseanalysis.infra.ocr.OcrRunStatus;
import com.moonligh.caseanalysis.infra.ocr.PaddleAiStudioOcrClient;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 共享页级 OCR 执行器：全进程复用固定线程池（size=pageParallelism），避免每个 PDF 临时建池。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class PageOcrExecutor {

    private static final long POLL_INTERVAL_MS = 300;

    private final DashScopeVisionOcrClient visionOcrClient;
    private final PaddleAiStudioOcrClient paddleOcrClient;
    private final OcrProperties ocrProperties;
    private final PageLayoutVlAnalyzer pageLayoutVlAnalyzer;

    private final PagePreprocessor pagePreprocessor = new AdaptivePagePreprocessor();

    private ExecutorService pool;

    @PostConstruct
    void initPool() {
        int n = Math.max(1, ocrProperties.getPageParallelism());
        pool = Executors.newFixedThreadPool(n, r -> {
            Thread t = new Thread(r);
            t.setName("ocr-page");
            t.setDaemon(true);
            return t;
        });
        log.info("PageOcrExecutor 共享池已启动 size={}", n);
    }

    /** 单测不经 Spring 时手动建池。 */
    public void ensurePool() {
        if (pool == null) {
            initPool();
        }
    }

    @PreDestroy
    void shutdown() {
        if (pool == null) {
            return;
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(30, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void runJobs(
            List<OcrJob> jobs,
            RecognizedPage[] slot,
            ConcurrentLinkedQueue<String> conflictNotes,
            BiConsumer<Integer, Integer> progress,
            AtomicInteger done,
            int totalPages) {
        if (jobs == null || jobs.isEmpty()) {
            return;
        }
        ensurePool();
        OcrPromptContext.Batch promptBatch = OcrPromptContext.currentBatch();
        visionOcrClient.freezePromptBatch(promptBatch, jobs.stream().map(OcrJob::pageNo).toList());
        long started = System.currentTimeMillis();
        log.info(
                "OCR 并行开始 jobs={}, sharedPoolCap={}",
                jobs.size(),
                Math.max(1, ocrProperties.getPageParallelism()));
        // 页真正开始执行的时刻：排队等待不该计入该页的超时预算
        Map<Integer, Long> startedAtMs = new ConcurrentHashMap<>();
        int secondReadLimit=(int)Math.ceil(jobs.size()*Math.max(0,Math.min(1,ocrProperties.getSecondReadMaxRatio())));
        AtomicInteger secondReadGranted=new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>(jobs.size());
        for (OcrJob job : jobs) {
            futures.add(pool.submit(LlmUsageScope.wrap(() -> OcrPromptContext.runWith(promptBatch, () -> {
                startedAtMs.put(job.index(), System.currentTimeMillis());
                PageQualityProfile quality = PageQualityAnalyzer.analyze(job.pageNo(), job.png(), job.quality().name());
                PreprocessResult preprocessed = pagePreprocessor.process(job.pageNo(), job.png(), quality);
                OcrJob effective = new OcrJob(job.index(), job.pageNo(), job.route(), job.nativeText(),
                        job.quality(), preprocessed.getProcessedPng());
                RecognizedPage page = finishOcrJob(effective, conflictNotes,secondReadGranted,secondReadLimit);
                String resolvedEngine = StringUtils.hasText(page.getOcrEngine()) ? page.getOcrEngine()
                        : (paddleOcrClient != null && paddleOcrClient.isEnabled() ? "paddle" : "dashscope");
                page = page.toBuilder()
                        .previewPng(preprocessed.getOriginalPng())
                        .qualityProfile(preprocessed.getBefore())
                        .preprocessingTransforms(preprocessed.getTransforms())
                        .routeReasons(routeReasons(job, page, preprocessed))
                        .ocrEngine(resolvedEngine)
                        .build();
                slot[job.index()] = page;
                notifyProgress(progress, done.incrementAndGet(), totalPages);
                return null;
            }))));
        }
        long pageTimeoutMs = Math.max(5, ocrProperties.getPageOcrTimeoutSeconds()) * 1000L;
        for (int i = 0; i < futures.size(); i++) {
            OcrJob job = jobs.get(i);
            Future<?> f = futures.get(i);
            try {
                awaitPage(f, job.index(), startedAtMs, pageTimeoutMs);
            } catch (TimeoutException e) {
                f.cancel(true);
                timeoutPage(job, slot, conflictNotes, pageTimeoutMs, progress, done, totalPages);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("OCR 并行被中断", e);
            } catch (ExecutionException e) {
                throw new IllegalStateException("OCR 并行失败：" + e.getCause().getMessage(), e.getCause());
            }
        }
        log.info("OCR 并行结束 jobs={}, elapsedMs={}", jobs.size(), System.currentTimeMillis() - started);
    }

    /**
     * 定点条带补刀（最多 {@code targetedBandOcrMaxPerFile} 次）：
     * <ul>
     *   <li>主体残缺（空格断字有限公司）→ 顶栏</li>
     *   <li>签章页/末页无履约日期或异常 → 底栏</li>
     * </ul>
     * 通用启发式，无文件名特判；失败则保留原页。
     */
    public void applyTargetedPatches(
            List<OcrJob> jobs,
            RecognizedPage[] slot,
            ConcurrentLinkedQueue<String> conflictNotes,
            int totalPages) {
        if (!ocrProperties.isTargetedBandOcrEnabled()
                || jobs == null
                || jobs.isEmpty()
                || slot == null
                || !isAnyOcrEngineReady()) {
            return;
        }
        int budget = Math.max(0, ocrProperties.getTargetedBandOcrMaxPerFile());
        if (budget <= 0) {
            return;
        }
        Map<Integer, OcrJob> byIndex = new java.util.HashMap<>();
        for (OcrJob job : jobs) {
            byIndex.put(job.index(), job);
        }
        int used = 0;
        for (int i = 0; i < slot.length && used < budget; i++) {
            RecognizedPage page = slot[i];
            OcrJob job = byIndex.get(i);
            if (page == null || job == null || job.png() == null) {
                continue;
            }
            String text = page.getMergedText();
            if (page.getStatus() != PageRecognizeStatus.SUCCESS) {
                continue;
            }
            if (!TruncatedEntityDetector.hasTruncatedCompany(text)) {
                continue;
            }
            if (!(TruncatedEntityDetector.hasFormHeader(text) || page.getPageNo() <= 2)) {
                continue;
            }
            double top = Math.max(0.15, Math.min(0.5, ocrProperties.getTargetedBandTopFraction()));
            if (tryBandPatch(job, slot, i, conflictNotes, 0, top, "表头条带", true)) {
                used++;
                log.info("定点补刀·主体残缺 pageNo={}, band=top", job.pageNo());
            }
        }
        for (int i = 0; i < slot.length && used < budget; i++) {
            RecognizedPage page = slot[i];
            OcrJob job = byIndex.get(i);
            if (job == null || job.png() == null) {
                continue;
            }
            if (!needsStampDatePatch(page, job.pageNo(), totalPages)) {
                continue;
            }
            double from = Math.max(0.35, Math.min(0.85, ocrProperties.getTargetedBandBottomFromFraction()));
            boolean recoverUnreadable = page == null || page.getStatus() != PageRecognizeStatus.SUCCESS;
            if (tryBandPatch(job, slot, i, conflictNotes, from, 1.0, "签章条带", recoverUnreadable)) {
                used++;
                log.info("定点补刀·签章日期 pageNo={}, band=bottom", job.pageNo());
            }
        }
        if (used > 0) {
            log.info("定点条带补刀完成 used={}/{}", used, budget);
        }
    }

    static boolean needsStampDatePatch(RecognizedPage page, int pageNo, int totalPages) {
        boolean lastish = totalPages > 0 && (pageNo == totalPages || pageNo >= totalPages - 1);
        if (page == null || page.getStatus() != PageRecognizeStatus.SUCCESS) {
            return lastish;
        }
        String text = page.getMergedText() == null ? "" : page.getMergedText();
        boolean stampish = page.getLayoutKind() == PageLayoutKind.PHOTO_STAMP
                || text.contains("盖章")
                || text.contains("签章")
                || text.contains("公章")
                || text.contains("签字");
        if (!stampish && !lastish) {
            return false;
        }
        if (!stampish && lastish && !TruncatedEntityDetector.hasFormHeader(text) && text.length() > 200) {
            return false;
        }
        return !DATE_LIKE.matcher(text).find();
    }

    private static final java.util.regex.Pattern DATE_LIKE = java.util.regex.Pattern.compile(
            "\\d{4}\\s*年\\s*\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日|\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}");

    private boolean tryBandPatch(
            OcrJob job,
            RecognizedPage[] slot,
            int index,
            ConcurrentLinkedQueue<String> conflictNotes,
            double y0,
            double y1,
            String label,
            boolean allowReplaceUnreadable) {
        byte[] crop = BandCropUtil.cropVertical(job.png(), y0, y1);
        if (crop == null || crop.length < 32) {
            return false;
        }
        int timeoutSec = Math.min(20, Math.max(12, ocrProperties.getPageOcrTimeoutRetrySeconds()));
        ExecutorService one = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ocr-band-patch");
            t.setDaemon(true);
            return t;
        });
        try {
            OcrPromptContext.Batch promptBatch = OcrPromptContext.currentBatch();
            Future<String> future = one.submit(() -> OcrPromptContext.runWith(
                    promptBatch,
                    () -> runOcrWithFallback(crop, "image/png", job.pageNo(), OcrPromptStrategy.DEFAULT)));
            String raw = future.get(timeoutSec, TimeUnit.SECONDS);
            String patch = OcrContentNormalizer.normalize(raw);
            if (!hasEnoughOcr(patch)) {
                return false;
            }
            RecognizedPage old = slot[index];
            if (old == null || old.getStatus() != PageRecognizeStatus.SUCCESS) {
                if (!allowReplaceUnreadable) {
                    return false;
                }
                PageLayoutAnalyzer.Guess layout =
                        new PageLayoutAnalyzer.Guess(PageLayoutKind.PHOTO_STAMP, 0.5);
                slot[index] = finishWholePageOcr(
                        job, layout, patch, conflictNotes, RecognizeStrategy.WHOLE_PAGE, true);
                conflictNotes.add("第" + job.pageNo() + "页：" + label + "补识别已恢复");
                return slot[index] != null && slot[index].getStatus() == PageRecognizeStatus.SUCCESS;
            }
            String before = old.getMergedText();
            boolean entityOk = TruncatedEntityDetector.hasTruncatedCompany(before)
                    && TruncatedEntityDetector.looksMoreComplete(before, patch);
            boolean dateOk = !DATE_LIKE.matcher(before).find() && DATE_LIKE.matcher(patch).find();
            if (!entityOk && !dateOk) {
                if (label.contains("表头")
                        && patch.length() >= 8
                        && (patch.contains("有限公司") || patch.contains("验收") || patch.contains("供货"))) {
                    entityOk = true;
                } else {
                    return false;
                }
            }
            String merged = OcrContentNormalizer.normalize(
                    "【" + label + "补识别】\n" + patch + "\n" + before);
            slot[index] = old.toBuilder()
                    .mergedText(merged)
                    .ocrText((old.getOcrText() == null ? "" : old.getOcrText()) + "\n" + patch)
                    .fallbackUsed(true)
                    .build();
            conflictNotes.add("第" + job.pageNo() + "页：已" + label + "补识别");
            return true;
        } catch (TimeoutException te) {
            log.warn("定点补刀超时 pageNo={}, label={}", job.pageNo(), label);
            return false;
        } catch (Exception e) {
            log.warn(
                    "定点补刀失败 pageNo={}, label={}, err={}",
                    job.pageNo(),
                    label,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            return false;
        } finally {
            one.shutdownNow();
        }
    }

    private boolean isAnyOcrEngineReady() {
        return (visionOcrClient != null && visionOcrClient.hasCredentials())
                || (paddleOcrClient != null && paddleOcrClient.isEnabled());
    }

    private List<String> routeReasons(OcrJob job, RecognizedPage page, PreprocessResult result) {
        OcrRouteDecision decision = new DefaultOcrRoutingPolicy(
                paddleOcrClient != null && paddleOcrClient.isEnabled() ? "paddle" : "dashscope", "dashscope")
                .decide(result.getBefore(), job.quality(), page.getLayoutKind(), job.route());
        List<String> reasons = new ArrayList<>(decision.getReasons());
        if (decision.isRequireSecondRead()) reasons.add("SECOND_READ_REQUIRED");
        if (result.getTransforms() != null) {
            result.getTransforms().forEach(t -> reasons.add("PREPROCESS_" + t.getCode()));
        }
        return List.copyOf(reasons);
    }

    /**
     * 等这一页完成。超时只按「该页已开始执行的时长」计算——共享池排满时后面的页会先排队，
     * 若按提交时刻计时，排队本身就会把它们全判成超时。
     */
    private static void awaitPage(Future<?> f, int jobIndex, Map<Integer, Long> startedAtMs, long timeoutMs)
            throws InterruptedException, ExecutionException, TimeoutException {
        while (true) {
            try {
                f.get(POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
                return;
            } catch (TimeoutException notYet) {
                Long startedAt = startedAtMs.get(jobIndex);
                if (startedAt != null && System.currentTimeMillis() - startedAt > timeoutMs) {
                    throw notYet;
                }
            }
        }
    }

    private void timeoutPage(
            OcrJob job,
            RecognizedPage[] slot,
            ConcurrentLinkedQueue<String> conflictNotes,
            long timeoutMs,
            BiConsumer<Integer, Integer> progress,
            AtomicInteger done,
            int totalPages) {
        long seconds = timeoutMs / 1000L;
        log.warn("OCR 页超时已跳过 pageNo={}, timeoutSeconds={}", job.pageNo(), seconds);
        // 极小概率上该页在取消前刚好完成，已有结果不覆盖
        if (slot[job.index()] != null) {
            return;
        }
        if (ocrProperties.isPageOcrTimeoutRetryEnabled() && shouldRetryTimeout(job, totalPages)) {
            RecognizedPage retried = tryTimeoutLightweightRetry(job, conflictNotes);
            if (retried != null && retried.getStatus() == PageRecognizeStatus.SUCCESS) {
                log.info("OCR 超时轻量重试成功 pageNo={}", job.pageNo());
                slot[job.index()] = retried;
                notifyProgress(progress, done.incrementAndGet(), totalPages);
                return;
            }
        } else if (ocrProperties.isPageOcrTimeoutRetryEnabled()) {
            log.info(
                    "OCR 超时跳过重试（非优先页）pageNo={}, totalPages={}",
                    job.pageNo(),
                    totalPages);
        }
        conflictNotes.add("第" + job.pageNo() + "页：识别超时（超过 " + seconds + " 秒）已跳过，请查看原件");
        slot[job.index()] = unreadable(
                job.pageNo(),
                job.route(),
                job.nativeText(),
                job.quality(),
                job.png(),
                "本页识别超时（超过 " + seconds + " 秒），已跳过");
        notifyProgress(progress, done.incrementAndGet(), totalPages);
    }

    private boolean shouldRetryTimeout(OcrJob job, int totalPages) {
        if (!ocrProperties.isPageOcrTimeoutRetryPriorityOnly()) {
            return true;
        }
        return isPriorityTimeoutPage(job, totalPages);
    }

    static boolean isPriorityTimeoutPage(OcrJob job, int totalPages) {
        if (job == null) {
            return false;
        }
        int p = job.pageNo();
        if (p <= 10) {
            return true;
        }
        if (totalPages > 0 && (p == totalPages || p >= totalPages - 1)) {
            return true;
        }
        String n = job.nativeText();
        if (StringUtils.hasText(n)) {
            if (n.contains("盖章") || n.contains("签章") || n.contains("合同专用章") || n.contains("公章")) {
                return true;
            }
            if (looksLikeTableNative(n) || PageLayoutAnalyzer.looksLikeInventoryPage(n)) {
                return true;
            }
            if (PageImportanceScorer.scoreText(n, 8) >= 40) {
                return true;
            }
        }
        // 扫描清单页常无原生字：图像多列表也纳入超时重试
        PageLayoutAnalyzer.Guess img = PageLayoutAnalyzer.guessFromImage(job.png());
        return img.kind() == PageLayoutKind.TABLE && img.confidence() >= 0.55;
    }

    /** 原生字弱信号：清单/多列表格页，超时也应重试以尽量捞回全文。 */
    static boolean looksLikeTableNative(String nativeText) {
        if (!StringUtils.hasText(nativeText)) {
            return false;
        }
        String n = nativeText;
        if (n.contains("设备清单")
                || n.contains("明细表")
                || n.contains("货物清单")
                || n.contains("数量") && n.contains("单价")
                || n.contains("序号") && (n.contains("金额") || n.contains("合计"))) {
            return true;
        }
        int tabs = 0;
        for (int i = 0; i < n.length(); i++) {
            if (n.charAt(i) == '\t') {
                tabs++;
                if (tabs >= 8) {
                    return true;
                }
            }
        }
        return false;
    }

    private RecognizedPage tryTimeoutLightweightRetry(
            OcrJob job, ConcurrentLinkedQueue<String> conflictNotes) {
        PageLayoutAnalyzer.Guess img = PageLayoutAnalyzer.guessFromImage(job.png());
        boolean tableRetry = looksLikeTableNative(job.nativeText())
                || PageLayoutAnalyzer.looksLikeInventoryPage(job.nativeText())
                || (img.kind() == PageLayoutKind.TABLE && img.confidence() >= 0.55);
        int retrySec = tableRetry
                ? Math.max(45, ocrProperties.getPageOcrTimeoutRetrySeconds() * 2)
                : Math.max(15, ocrProperties.getPageOcrTimeoutRetrySeconds());
        ExecutorService one = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ocr-timeout-retry");
            t.setDaemon(true);
            return t;
        });
        try {
            Future<RecognizedPage> future = one.submit(() -> {
                OcrPromptStrategy retryStrategy =
                        tableRetry ? OcrPromptStrategy.TABLE : OcrPromptStrategy.DEFAULT;
                String ocr = runOcrWithFallback(
                        job.png(), "image/png", job.pageNo(), retryStrategy);
                PageLayoutKind kind = retryStrategy == OcrPromptStrategy.TABLE
                        ? PageLayoutKind.TABLE
                        : PageLayoutKind.UNKNOWN;
                PageLayoutAnalyzer.Guess layout = new PageLayoutAnalyzer.Guess(kind, 0.3);
                return finishWholePageOcr(
                        job, layout, ocr, conflictNotes, RecognizeStrategy.WHOLE_PAGE, true);
            });
            return future.get(retrySec, TimeUnit.SECONDS);
        } catch (TimeoutException te) {
            log.warn("OCR 超时轻量重试仍超时 pageNo={}, retrySeconds={}", job.pageNo(), retrySec);
            return null;
        } catch (Exception e) {
            log.warn(
                    "OCR 超时轻量重试失败 pageNo={}, err={}",
                    job.pageNo(),
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            return null;
        } finally {
            one.shutdownNow();
        }
    }

    private RecognizedPage finishOcrJob(OcrJob job, ConcurrentLinkedQueue<String> conflictNotes,
            AtomicInteger secondReadGranted,int secondReadLimit) {
        LayoutDecision decision = resolveLayout(job.png(), job.nativeText());
        PageLayoutAnalyzer.Guess layout = refineLayoutForOcr(decision.guess(), job);
        PageQualityProfile quality=PageQualityAnalyzer.analyze(job.pageNo(),job.png(),job.quality().name());
        OcrRouteDecision routeDecision=new DefaultOcrRoutingPolicy(
                paddleOcrClient!=null&&paddleOcrClient.isEnabled()?"paddle":"dashscope","secondary")
                .decide(quality,job.quality(),layout.kind(),job.route());
        boolean secondRead=routeDecision.isRequireSecondRead()&&acquireSecondRead(secondReadGranted,secondReadLimit);

        if (RegionOcrPolicy.shouldTryRegionOcr(layout, decision.vlBoxes(), ocrProperties)) {
            RecognizedPage byRegion = tryRecognizeByRegion(job, layout, conflictNotes, decision.vlBoxes(),secondRead);
            if (byRegion != null) {
                return byRegion;
            }
        }

        OcrPromptStrategy strategy = ocrProperties.isLayoutAwareEnabled()
                ? PageLayoutAnalyzer.toPromptStrategySafe(layout.kind(), job.nativeText())
                : OcrPromptStrategy.DEFAULT;
        // 策略与 layout 不一致时（条款禁 TABLE / 禁 CHAT）同步回写，避免后处理按错形态
        if (strategy == OcrPromptStrategy.DEFAULT
                && (layout.kind() == PageLayoutKind.TABLE || layout.kind() == PageLayoutKind.CHAT_SCREENSHOT)) {
            layout = new PageLayoutAnalyzer.Guess(PageLayoutKind.PLAIN_TEXT, layout.confidence());
        } else if (strategy == OcrPromptStrategy.TABLE && layout.kind() != PageLayoutKind.TABLE) {
            layout = new PageLayoutAnalyzer.Guess(PageLayoutKind.TABLE, Math.max(0.7, layout.confidence()));
        }
        log.info(
                "页 OCR 策略 pageNo={} layoutKind={} confidence={} strategy={}",
                job.pageNo(),
                layout.kind(),
                String.format("%.2f", layout.confidence()),
                strategy);
        OcrExecutionBundle ocr = runOcrDetailedWithFallback(job.png(), "image/png", job.pageNo(), strategy,secondRead);
        return finishWholePageOcr(job, layout, ocr, conflictNotes, RecognizeStrategy.WHOLE_PAGE, false);
    }

    private static boolean acquireSecondRead(AtomicInteger granted,int limit){
        if(limit<=0)return false;while(true){int current=granted.get();if(current>=limit)return false;
            if(granted.compareAndSet(current,current+1))return true;}
    }

    /**
     * 精修版面（通用、不绑具体案卷）：
     * <ul>
     *   <li>有文本清单/表头信号 → 升 TABLE</li>
     *   <li>有条款正文信号 → 禁止 TABLE/CHAT</li>
     *   <li>无时间戳 → 禁止 CHAT</li>
     *   <li>禁止「纯图像多列」强制 TABLE（扫描正文易误伤）</li>
     * </ul>
     */
    private PageLayoutAnalyzer.Guess refineLayoutForOcr(PageLayoutAnalyzer.Guess layout, OcrJob job) {
        String n = job == null ? "" : job.nativeText();
        PageLayoutAnalyzer.Guess base = layout == null
                ? new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.0)
                : layout;

        if (PageLayoutAnalyzer.looksLikeClausePage(n)
                && !PageLayoutAnalyzer.looksLikeInventoryPage(n)
                && (base.kind() == PageLayoutKind.TABLE || base.kind() == PageLayoutKind.CHAT_SCREENSHOT)) {
            log.info("页 OCR 条款页降级 {}→PLAIN pageNo={}", base.kind(), job.pageNo());
            return new PageLayoutAnalyzer.Guess(PageLayoutKind.PLAIN_TEXT, 0.6);
        }
        if (base.kind() == PageLayoutKind.CHAT_SCREENSHOT
                && !PageLayoutAnalyzer.hasChatTimeSignals(n)) {
            return new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, base.confidence());
        }
        // 文本侧清单/表结构：唯一允许的「强制升 TABLE」（与具体文件无关）
        if (base.kind() != PageLayoutKind.TABLE
                && (looksLikeTableNative(n) || PageLayoutAnalyzer.looksLikeInventoryPage(n))) {
            log.info("页 OCR 升 TABLE（文本表结构信号） pageNo={}", job.pageNo());
            return new PageLayoutAnalyzer.Guess(PageLayoutKind.TABLE, 0.72);
        }
        // 图像已判 TABLE：仅当来自表线启发式（analyze/guessFromImage），不再二次「多列强制」
        return base;
    }

    private LayoutDecision resolveLayout(byte[] png, String nativeText) {
        if (!ocrProperties.isLayoutAwareEnabled()
                || "off".equalsIgnoreCase(trimMode(ocrProperties.getLayoutAnalyzeMode()))) {
            return new LayoutDecision(new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.0), null);
        }
        PageLayoutAnalyzer.Guess heuristic = PageLayoutAnalyzer.analyze(png, nativeText);
        boolean wantVl = ocrProperties.isLayoutVlEnabled()
                && !"heuristic".equalsIgnoreCase(trimMode(ocrProperties.getLayoutAnalyzeMode()))
                && (heuristic.kind() == PageLayoutKind.UNKNOWN
                        || heuristic.confidence() < ocrProperties.getLayoutMinConfidence());
        PageLayoutAnalyzer.Guess decided;
        List<PageLayoutVlAnalyzer.RegionBox> boxes = null;
        if (!wantVl || pageLayoutVlAnalyzer == null || !pageLayoutVlAnalyzer.isEnabled()) {
            decided = heuristic;
        } else {
            Optional<PageLayoutVlAnalyzer.VlLayout> vl = pageLayoutVlAnalyzer.analyze(png);
            if (vl.isEmpty()) {
                decided = heuristic;
            } else {
                PageLayoutVlAnalyzer.VlLayout v = vl.get();
                boxes = v.regions();
                decided = new PageLayoutAnalyzer.Guess(
                        v.kind() == PageLayoutKind.UNKNOWN ? heuristic.kind() : v.kind(),
                        Math.max(heuristic.confidence(), v.confidence()));
            }
        }
        return new LayoutDecision(downgradeLowConfidence(decided), boxes);
    }

    /** 低置信不硬绑形态；TABLE/FORM 略放宽，CHAT 保持严格。 */
    private PageLayoutAnalyzer.Guess downgradeLowConfidence(PageLayoutAnalyzer.Guess guess) {
        if (guess == null) {
            return new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.0);
        }
        if (guess.kind() == PageLayoutKind.UNKNOWN) {
            return guess;
        }
        double min = ocrProperties.getLayoutMinConfidence();
        // PLAIN 与 DEFAULT 等价，不必打成 UNKNOWN（减少噪音日志）
        if (guess.kind() == PageLayoutKind.PLAIN_TEXT) {
            return guess;
        }
        // 表格/表单：0.40 以上保留，避免清单扫描页被一刀切掉
        if ((guess.kind() == PageLayoutKind.TABLE || guess.kind() == PageLayoutKind.FORM_RECEIPT)
                && guess.confidence() >= 0.40) {
            return guess;
        }
        if (guess.kind() == PageLayoutKind.PHOTO_STAMP && guess.confidence() >= 0.45) {
            return guess;
        }
        // CHAT 必须过完整阈值
        if (guess.kind() == PageLayoutKind.CHAT_SCREENSHOT && guess.confidence() < min) {
            log.info(
                    "版面置信不足，回退 UNKNOWN/DEFAULT layoutKind={} confidence={} min={}",
                    guess.kind(),
                    String.format("%.2f", guess.confidence()),
                    min);
            return new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, guess.confidence());
        }
        if (guess.confidence() >= min) {
            return guess;
        }
        log.info(
                "版面置信不足，回退 UNKNOWN/DEFAULT layoutKind={} confidence={} min={}",
                guess.kind(),
                String.format("%.2f", guess.confidence()),
                min);
        return new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, guess.confidence());
    }

    private static String trimMode(String mode) {
        return mode == null ? "" : mode.trim();
    }

    private record LayoutDecision(
            PageLayoutAnalyzer.Guess guess, List<PageLayoutVlAnalyzer.RegionBox> vlBoxes) {}

    /**
     * 分区 OCR；成功返回页结果；失败返回 null（由调用方整页 OCR）。
     * 分区几乎全失败且开启回退时，内部直接整页 OCR 并标记 fallbackUsed。
     */
    private RecognizedPage tryRecognizeByRegion(
            OcrJob job,
            PageLayoutAnalyzer.Guess layout,
            ConcurrentLinkedQueue<String> conflictNotes,
            List<PageLayoutVlAnalyzer.RegionBox> vlBoxes,
            boolean pageSecondRead) {
        int max = Math.max(2, ocrProperties.getMaxRegionsPerPage());
        List<PageRegion> skeleton = List.of();
        if (vlBoxes != null && vlBoxes.size() >= 2) {
            skeleton = PageRegionSplitter.splitFromBoxes(job.png(), vlBoxes, max);
        }
        if (skeleton.size() < 2) {
            skeleton = PageRegionSplitter.split(job.png(), max);
        }
        if (skeleton.size() < 2) {
            return null;
        }
        List<PageRegion> recognized = new ArrayList<>(skeleton.size());
        List<OcrTextBlock> primaryBlocks=new ArrayList<>(),secondaryBlocks=new ArrayList<>();
        List<String> secondaryTexts=new ArrayList<>(),primaryEngines=new ArrayList<>(),secondaryEngines=new ArrayList<>();
        for (PageRegion r : skeleton) {
            OcrPromptStrategy st = PageLayoutAnalyzer.toPromptStrategySafe(r.getKind(), job.nativeText());
            boolean regionSecond=pageSecondRead&&isHighRiskRegion(r.getKind());
            OcrExecutionBundle runs=runOcrDetailedWithFallback(r.getCropPng(),"image/png",job.pageNo(),st,regionSecond);
            PageOcrResult primary=runs==null?null:runs.primary(),secondary=runs==null?null:runs.secondary();
            String raw=primary==null?"":primary.getRawText();
            if(primary!=null){primaryEngines.add(primary.getEngine());primaryBlocks.addAll(toPageBlocks(primary.getBlocks(),r,job.png(),job.pageNo()));}
            if(secondary!=null){secondaryEngines.add(secondary.getEngine());secondaryBlocks.addAll(toPageBlocks(secondary.getBlocks(),r,job.png(),job.pageNo()));
                if(StringUtils.hasText(secondary.getRawText()))secondaryTexts.add(secondary.getRawText());}
            if (r.getKind() == PageLayoutKind.TABLE) {
                raw = applyTablePostprocess(raw);
            }
            String norm = OcrContentNormalizer.normalize(raw);
            boolean ok = hasEnoughOcr(norm);
            recognized.add(r.toBuilder()
                    .pageNo(job.pageNo())
                    .text(ok ? norm : (raw == null ? "" : raw))
                    .status(ok ? PageRecognizeStatus.SUCCESS : PageRecognizeStatus.UNREADABLE)
                    .cropPng(null)
                    .build());
        }
        int useful = RegionMerge.successUsefulCount(recognized, ocrProperties.getUnreadableMinChars());
        String merged = RegionMerge.merge(recognized);
        if (useful == 0
                || !hasEnoughOcr(merged)
                || !RegionOcrPolicy.acceptPartialMerge(useful, recognized.size(), ocrProperties)) {
            if (ocrProperties.isRegionFallbackWholePage()) {
                OcrPromptStrategy strategy = PageLayoutAnalyzer.toPromptStrategySafe(layout.kind(), job.nativeText());
                OcrExecutionBundle ocr = runOcrDetailedWithFallback(job.png(), "image/png", job.pageNo(), strategy,pageSecondRead);
                if (useful > 0 && useful < recognized.size()) {
                    conflictNotes.add("第" + job.pageNo() + "页：分区不完整，已回退整页 OCR");
                } else {
                    conflictNotes.add("第" + job.pageNo() + "页：分区识别无效，已回退整页 OCR");
                }
                return finishWholePageOcr(job, layout, ocr, conflictNotes, RecognizeStrategy.WHOLE_PAGE, true);
            }
            return null;
        }
        String ocrJoined = merged;
        if (job.route() == PageRoute.HYBRID) {
            HybridTextMerger.MergeOutcome hy = HybridTextMerger.merge(job.nativeText(), merged);
            if (hy.conflicts() != null) {
                for (String c : hy.conflicts()) {
                    conflictNotes.add("第" + job.pageNo() + "页：" + c);
                }
            }
            if (hasEnoughOcr(hy.mergedText())) {
                merged = hy.mergedText();
            }
        } else {
            merged = OcrContentNormalizer.normalize(merged);
        }
        if (!hasEnoughOcr(merged)) {
            if (ocrProperties.isRegionFallbackWholePage()) {
                OcrPromptStrategy strategy = PageLayoutAnalyzer.toPromptStrategySafe(layout.kind(), job.nativeText());
                OcrExecutionBundle ocr = runOcrDetailedWithFallback(job.png(), "image/png", job.pageNo(), strategy,pageSecondRead);
                return finishWholePageOcr(job, layout, ocr, conflictNotes, RecognizeStrategy.WHOLE_PAGE, true);
            }
            return withLayout(unreadable(
                    job.pageNo(),
                    job.route(),
                    job.nativeText(),
                    job.quality(),
                    job.png(),
                    "分区合并后仍无有效文字"), layout);
        }
        return RecognizedPage.builder()
                .pageNo(job.pageNo())
                .route(job.route())
                .status(PageRecognizeStatus.SUCCESS)
                .nativeText(job.route() == PageRoute.HYBRID
                        ? job.nativeText()
                        : (job.quality() == NativeTextQualityScorer.Quality.POOR ? "" : job.nativeText()))
                .ocrText(ocrJoined)
                .mergedText(merged)
                .nativeQuality(job.quality().name())
                .previewPng(job.png())
                .ocrModel(ocrProperties.getModel())
                .layoutKind(PageLayoutKind.MIXED)
                .layoutConfidence(layout.confidence())
                .regions(List.copyOf(recognized))
                .recognizeStrategy(RecognizeStrategy.BY_REGION)
                .fallbackUsed(false)
                .blocks(List.copyOf(primaryBlocks))
                .ocrEngine(singleOrMixed(primaryEngines))
                .secondaryOcrText(secondaryTexts.isEmpty()?null:String.join("\n",secondaryTexts))
                .secondaryOcrEngine(singleOrMixed(secondaryEngines))
                .secondaryBlocks(List.copyOf(secondaryBlocks))
                .build();
    }

    private static boolean isHighRiskRegion(PageLayoutKind kind){return kind==PageLayoutKind.TABLE
            ||kind==PageLayoutKind.FORM_RECEIPT||kind==PageLayoutKind.CHAT_SCREENSHOT||kind==PageLayoutKind.PHOTO_STAMP;}

    private static String singleOrMixed(List<String> values){return values.stream().filter(StringUtils::hasText)
            .distinct().reduce((a,b)->a.equals(b)?a:"mixed").orElse(null);}

    static List<OcrTextBlock> toPageBlocks(List<OcrTextBlock> blocks,PageRegion region,byte[] pagePng,int pageNo){
        if(blocks==null||blocks.isEmpty())return List.of();int[] pageSize=imageSize(pagePng);List<OcrTextBlock> out=new ArrayList<>();
        int order=0;for(OcrTextBlock block:blocks){BoundingBox b=block.getBbox(),mapped=null;
            if(b!=null&&b.getPageWidth()>0&&b.getPageHeight()>0&&pageSize[0]>0&&pageSize[1]>0){
                double regionX=region.getBboxX()*pageSize[0],regionY=region.getBboxY()*pageSize[1];
                double regionW=region.getBboxW()*pageSize[0],regionH=region.getBboxH()*pageSize[1];
                mapped=BoundingBox.builder().x(regionX+b.getX()/b.getPageWidth()*regionW)
                        .y(regionY+b.getY()/b.getPageHeight()*regionH).width(b.getWidth()/b.getPageWidth()*regionW)
                        .height(b.getHeight()/b.getPageHeight()*regionH).pageWidth(pageSize[0]).pageHeight(pageSize[1]).build();}
            out.add(OcrTextBlock.builder().blockId(region.getRegionId()+"_b"+(++order)).pageNo(pageNo)
                    .type(block.getType()).rawText(block.getRawText()).normalizedText(block.getNormalizedText()).bbox(mapped)
                    .detectionConfidence(block.getDetectionConfidence()).recognitionConfidence(block.getRecognitionConfidence())
                    .readingOrder(order).engine(block.getEngine()).model(block.getModel()).textHash(block.getTextHash()).build());}
        return List.copyOf(out);
    }

    private static int[] imageSize(byte[] png){try{var image=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        return image==null?new int[]{0,0}:new int[]{image.getWidth(),image.getHeight()};}catch(Exception e){return new int[]{0,0};}}

    private RecognizedPage finishWholePageOcr(
            OcrJob job, PageLayoutAnalyzer.Guess layout, OcrExecutionBundle runs,
            ConcurrentLinkedQueue<String> conflictNotes, RecognizeStrategy strategy, boolean fallbackUsed) {
        PageOcrResult run=runs==null?null:runs.primary();
        String text = run == null ? "" : run.getRawText();
        RecognizedPage page = finishWholePageOcr(job, layout, text, conflictNotes, strategy, fallbackUsed);
        if (run == null) return page;
        PageOcrResult second=runs.secondary();
        return page.toBuilder().blocks(run.getBlocks()).ocrConfidence(run.getEngineConfidence())
                .ocrEngine(run.getEngine()).ocrModel(run.getModel()).ocrModelVersion(run.getModelVersion())
                .secondaryOcrText(second==null?null:second.getRawText())
                .secondaryOcrEngine(second==null?null:second.getEngine())
                .secondaryOcrModel(second==null?null:second.getModel())
                .secondaryBlocks(second==null?null:second.getBlocks()).build();
    }

    private String applyTablePostprocess(String ocr) {
        if (!ocrProperties.isTableOcrPostprocessEnabled() || !StringUtils.hasText(ocr)) {
            return ocr == null ? "" : ocr;
        }
        return TableOcrPostProcessor.joinBrokenRows(ocr);
    }

    private RecognizedPage finishWholePageOcr(
            OcrJob job,
            PageLayoutAnalyzer.Guess layout,
            String ocr,
            ConcurrentLinkedQueue<String> conflictNotes,
            RecognizeStrategy strategy,
            boolean fallbackUsed) {
        if (layout != null && layout.kind() == PageLayoutKind.TABLE) {
            ocr = applyTablePostprocess(ocr);
        }
        if (!hasEnoughOcr(ocr)) {
            return withMeta(unreadable(
                    job.pageNo(),
                    job.route(),
                    job.nativeText(),
                    job.quality(),
                    job.png(),
                    "图像模糊或仅水印/无效文字，无法提取有效内容"), layout, null, strategy, fallbackUsed);
        }
        if (job.route() == PageRoute.HYBRID) {
            HybridTextMerger.MergeOutcome merged = HybridTextMerger.merge(job.nativeText(), ocr);
            if (!hasEnoughOcr(merged.mergedText())) {
                return withMeta(unreadable(
                        job.pageNo(),
                        job.route(),
                        job.nativeText(),
                        job.quality(),
                        job.png(),
                        "合并后仍无有效文字"), layout, null, strategy, fallbackUsed);
            }
            if (merged.conflicts() != null) {
                for (String c : merged.conflicts()) {
                    conflictNotes.add("第" + job.pageNo() + "页：" + c);
                }
            }
            return RecognizedPage.builder()
                    .pageNo(job.pageNo())
                    .route(PageRoute.HYBRID)
                    .status(PageRecognizeStatus.SUCCESS)
                    .nativeText(job.nativeText())
                    .ocrText(ocr)
                    .mergedText(merged.mergedText())
                    .nativeQuality(job.quality().name())
                    .previewPng(job.png())
                    .ocrModel(ocrProperties.getModel())
                    .layoutKind(layout.kind())
                    .layoutConfidence(layout.confidence())
                    .recognizeStrategy(strategy)
                    .fallbackUsed(fallbackUsed)
                    .build();
        }
        String merged = OcrContentNormalizer.normalize(ocr);
        if (!hasEnoughOcr(merged)) {
            return withMeta(unreadable(
                    job.pageNo(),
                    job.route(),
                    job.nativeText(),
                    job.quality(),
                    job.png(),
                    "图像模糊或仅水印/无效文字，无法提取有效内容"), layout, null, strategy, fallbackUsed);
        }
        return RecognizedPage.builder()
                .pageNo(job.pageNo())
                .route(PageRoute.IMAGE)
                .status(PageRecognizeStatus.SUCCESS)
                .nativeText(job.quality() == NativeTextQualityScorer.Quality.POOR ? "" : job.nativeText())
                .ocrText(ocr)
                .mergedText(merged)
                .nativeQuality(job.quality().name())
                .previewPng(job.png())
                .ocrModel(ocrProperties.getModel())
                .layoutKind(layout.kind())
                .layoutConfidence(layout.confidence())
                .recognizeStrategy(strategy)
                .fallbackUsed(fallbackUsed)
                .build();
    }

    private static RecognizedPage withLayout(RecognizedPage page, PageLayoutAnalyzer.Guess layout) {
        return withMeta(page, layout, page.getRegions(), page.getRecognizeStrategy(), page.getFallbackUsed());
    }

    private static RecognizedPage withMeta(
            RecognizedPage page,
            PageLayoutAnalyzer.Guess layout,
            List<PageRegion> regions,
            RecognizeStrategy strategy,
            Boolean fallbackUsed) {
        return page.toBuilder()
                .layoutKind(layout.kind())
                .layoutConfidence(layout.confidence())
                .regions(regions)
                .recognizeStrategy(strategy == null ? RecognizeStrategy.WHOLE_PAGE : strategy)
                .fallbackUsed(fallbackUsed)
                .build();
    }

    public String runOcrWithFallback(byte[] imageBytes, String mime, int pageNo) {
        return runOcrWithFallback(imageBytes, mime, pageNo, OcrPromptStrategy.DEFAULT);
    }

    /**
     * 兜底必须同时换模型与换策略：版面判错时沿用同一 prompt，主调用与兜底会犯同一个错误
     * （正文封面被判为聊天截图后，两次都按聊天 prompt 输出寥寥数字）。
     */
    static OcrPromptStrategy fallbackStrategyFor(OcrPromptStrategy primary) {
        // 主调用已是整页通用 prompt 仍失败，重复同一 prompt 无意义，改走分区后合并
        if (primary == null || primary == OcrPromptStrategy.DEFAULT) {
            return OcrPromptStrategy.MIXED;
        }
        return OcrPromptStrategy.DEFAULT;
    }

    public String runOcrWithFallback(byte[] imageBytes, String mime, int pageNo, OcrPromptStrategy strategy) {
        boolean tablePreferPaddle = strategy == OcrPromptStrategy.TABLE
                && ocrProperties.isTablePaddlePreferEnabled()
                && paddleOcrClient != null
                && paddleOcrClient.hasCredentials();
        if ((paddleOcrClient != null && paddleOcrClient.isEnabled()) || tablePreferPaddle) {
            OcrExecutionBundle bundle =
                    runOcrDetailedWithFallback(imageBytes, mime, pageNo, strategy, false);
            String text = preferResultText(bundle == null ? null : bundle.primary());
            if (hasEnoughOcr(text)) {
                return text.trim();
            }
            String paddleMsg = !StringUtils.hasText(text) ? "Paddle 无结果/失败" : "Paddle 字数不足(" + text.length() + ")";
            byte[] input = imageBytes;
            String inputMime = mime;
            if (strategy == OcrPromptStrategy.TABLE && ocrProperties.isTableLocalRotateEnabled()) {
                PageImageOrientation.Result orient = PageImageOrientation.correctForTableOcr(imageBytes);
                if (orient.rotated()) {
                    input = orient.png();
                    inputMime = "image/png";
                }
            }
            String fallback = ocrProperties.getFallbackModel();
            if (StringUtils.hasText(fallback)
                    && visionOcrClient != null
                    && visionOcrClient.hasCredentials()
                    && !"paddle".equalsIgnoreCase(trimProvider(fallback))) {
                OcrPromptStrategy fallbackStrategy = fallbackStrategyFor(strategy);
                log.warn(
                        "Paddle OCR 不佳，启用 DashScope 兜底 pageNo={}, reason={}, fallback={}, strategy={}->{}",
                        pageNo,
                        paddleMsg,
                        fallback,
                        strategy,
                        fallbackStrategy);
                Optional<String> second =
                        visionOcrClient.recognizeImage(input, inputMime, fallback.trim(), fallbackStrategy);
                if (second.isPresent() && hasEnoughOcr(second.get())) {
                    return second.get().trim();
                }
            }
            log.warn("OCR 页失败 pageNo={}, reason={}", pageNo, paddleMsg);
            return text == null ? "" : text.trim();
        }
        byte[] input = imageBytes;
        String inputMime = mime;
        if (strategy == OcrPromptStrategy.TABLE && ocrProperties.isTableLocalRotateEnabled()) {
            PageImageOrientation.Result orient = PageImageOrientation.correctForTableOcr(imageBytes);
            if (orient.rotated()) {
                input = orient.png();
                inputMime = "image/png";
            }
        }
        Optional<String> first = visionOcrClient.recognizeImage(input, inputMime, null, strategy);
        if (first.isPresent() && hasEnoughOcr(first.get())) {
            return first.get().trim();
        }
        String firstMsg = first.isEmpty() ? "主模型无结果/失败" : "主模型字数不足(" + first.get().length() + ")";
        String fallback = ocrProperties.getFallbackModel();
        if (!StringUtils.hasText(fallback) || fallback.equalsIgnoreCase(ocrProperties.getModel())) {
            log.warn("OCR 页失败且无兜底 pageNo={}, reason={}", pageNo, firstMsg);
            return first.map(String::trim).orElse("");
        }
        OcrPromptStrategy fallbackStrategy = fallbackStrategyFor(strategy);
        log.warn(
                "OCR 主模型不佳，启用兜底 pageNo={}, reason={}, fallback={}, strategy={}->{}",
                pageNo,
                firstMsg,
                fallback,
                strategy,
                fallbackStrategy);
        Optional<String> second = visionOcrClient.recognizeImage(input, inputMime, fallback.trim(), fallbackStrategy);
        if (second.isPresent() && hasEnoughOcr(second.get())) {
            log.info("OCR 兜底成功 pageNo={}, model={}, chars={}", pageNo, fallback, second.get().length());
            return second.get().trim();
        }
        // 两次都不足，多半是版面判错而非页面本身无字，留证据供统计版面误判率
        log.warn(
                "OCR 兜底仍失败 pageNo={}, model={}, 疑似版面误判 layoutStrategy={}",
                pageNo,
                fallback,
                strategy);
        return second.map(String::trim).orElse(first.map(String::trim).orElse(""));
    }

    private OcrExecutionBundle runOcrDetailedWithFallback(byte[] imageBytes,String mime,int pageNo,OcrPromptStrategy strategy,boolean requireSecond){
        byte[] input = imageBytes;
        String inputMime = mime;
        if (strategy == OcrPromptStrategy.TABLE && ocrProperties.isTableLocalRotateEnabled()) {
            PageImageOrientation.Result orient = PageImageOrientation.correctForTableOcr(imageBytes);
            if (orient.rotated()) {
                log.info("TABLE 页本地旋转校正 pageNo={}, degrees={}", pageNo, orient.degreesClockwise());
                input = orient.png();
                inputMime = "image/png";
            }
        }
        boolean tablePreferPaddle = strategy == OcrPromptStrategy.TABLE
                && ocrProperties.isTablePaddlePreferEnabled()
                && paddleOcrClient != null
                && paddleOcrClient.hasCredentials();
        boolean paddlePrimary = (paddleOcrClient != null && paddleOcrClient.isEnabled()) || tablePreferPaddle;
        boolean visionCreds = visionOcrClient != null && visionOcrClient.hasCredentials();
        boolean paddleCreds = paddleOcrClient != null && paddleOcrClient.hasCredentials();
        boolean paddleProviderEnabled = paddleOcrClient != null && paddleOcrClient.isEnabled();
        boolean secondaryAvailable = crossEngineSecondReadAvailable(
                paddlePrimary, paddleProviderEnabled, visionCreds, paddleCreds);
        PageOcrEngine primaryEngine = paddlePrimary ? paddleOcrClient : visionOcrClient;
        PageOcrEngine secondaryEngine = paddlePrimary ? visionOcrClient : paddleOcrClient;
        OcrPromptContext.Batch promptBatch = OcrPromptContext.currentBatch();
        OcrRequest request=OcrRequest.builder().pageNo(pageNo).image(input).mimeType(inputMime)
                .promptStrategy(strategy).needCoordinates(true).needTableStructure(true)
                .needSealRecognition(true).needCharacterConfidence(true).promptBatch(promptBatch).build();
        OcrRequest secondaryRequest=OcrRequest.builder().pageNo(pageNo).image(input).mimeType(inputMime)
                .modelOverride(paddlePrimary?ocrProperties.getFallbackModel():null)
                .promptStrategy(fallbackStrategyFor(strategy)).needCoordinates(true).needTableStructure(true)
                .needSealRecognition(true).needCharacterConfidence(true).promptBatch(promptBatch).build();
        PageOcrResult first;PageOcrResult second=null;
        if(requireSecond&&secondaryAvailable){
            CompletableFuture<PageOcrResult> primaryFuture=CompletableFuture.supplyAsync(()->
                    safeRecognize(primaryEngine,request,pageNo,"primary"));
            CompletableFuture<PageOcrResult> secondaryFuture=CompletableFuture.supplyAsync(()->
                    safeRecognize(secondaryEngine,secondaryRequest,pageNo,"secondary"));
            first=primaryFuture.join();second=secondaryFuture.join();
        }else{
            first=safeRecognize(primaryEngine,request,pageNo,"primary");
            if(first==null||!hasEnoughOcr(preferResultText(first))){
                if(secondaryAvailable){
                    second=safeRecognize(secondaryEngine,secondaryRequest,pageNo,"secondary");
                }else if(visionCreds && !paddlePrimary){
                    // DashScope 主识别失败：同引擎换 Prompt 重试，不空等 Paddle 异步任务
                    second=safeRecognize(visionOcrClient,secondaryRequest,pageNo,"prompt-retry");
                }
            }
        }
        first = enrichWithBlockText(first);
        second = enrichWithBlockText(second);
        if((first==null||!hasEnoughOcr(preferResultText(first)))&&second!=null&&hasEnoughOcr(preferResultText(second)))
            return new OcrExecutionBundle(second,first);
        return new OcrExecutionBundle(first,second);
    }

    /** 有坐标块时用块重建正文，减少只依赖 Markdown。 */
    private PageOcrResult enrichWithBlockText(PageOcrResult result) {
        if (result == null) {
            return null;
        }
        String preferred = OcrBlockTextRebuilder.preferBlocksOrMarkdown(
                result.getBlocks(),
                StringUtils.hasText(result.getMarkdown()) ? result.getMarkdown() : result.getRawText(),
                ocrProperties.getUnreadableMinChars());
        if (!StringUtils.hasText(preferred) || preferred.equals(result.getRawText())) {
            return result;
        }
        return result.toBuilder().rawText(preferred).markdown(preferred).build();
    }

    private static String preferResultText(PageOcrResult r) {
        return r == null ? "" : (r.getRawText() == null ? "" : r.getRawText());
    }

    /**
     * 跨引擎二读只在对方引擎已作为主路径启用时开启。
     * DashScope 主识别时，环境里有 Paddle token 不等于要等 Paddle 异步任务。
     */
    static boolean crossEngineSecondReadAvailable(
            boolean paddlePrimary,
            boolean paddleProviderEnabled,
            boolean visionCreds,
            boolean paddleCreds) {
        if (paddlePrimary) {
            return visionCreds;
        }
        return paddleProviderEnabled && paddleCreds;
    }

    private record OcrExecutionBundle(PageOcrResult primary,PageOcrResult secondary) {}

    private PageOcrResult safeRecognize(PageOcrEngine engine,OcrRequest request,int pageNo,String role){
        try{return engine==null?null:engine.recognize(request);}
        catch(Exception e){log.warn("OCR {} 引擎异常 pageNo={}, engine={}, message={}",role,pageNo,
                engine==null?"none":engine.engineCode(),e.getMessage());
            return PageOcrResult.builder().engine(engine==null?null:engine.engineCode()).status(OcrRunStatus.FAILED)
                    .rawText("").warnings(List.of(e.getMessage()==null?"OCR_FAILED":e.getMessage())).build();}
    }

    private static String trimProvider(String s) {
        return s == null ? "" : s.trim();
    }

    private RecognizedPage unreadable(
            int pageNo,
            PageRoute route,
            String nativeText,
            NativeTextQualityScorer.Quality quality,
            byte[] png,
            String reason) {
        return RecognizedPage.builder()
                .pageNo(pageNo)
                .route(route)
                .status(PageRecognizeStatus.UNREADABLE)
                .nativeText(nativeText == null ? "" : nativeText)
                .ocrText("")
                .mergedText("")
                .nativeQuality(quality == null ? "EMPTY" : quality.name())
                .failReason(reason)
                .userHint("请查看原件第 " + pageNo + " 页或上传更清晰扫描件；也可手动补充本页要点")
                .previewPng(png)
                .ocrModel(ocrProperties.getModel())
                .build();
    }

    private boolean hasEnoughOcr(String text) {
        return OcrContentNormalizer.isUseful(text, ocrProperties.getUnreadableMinChars());
    }

    private static void notifyProgress(BiConsumer<Integer, Integer> progress, int done, int total) {
        if (progress != null) {
            progress.accept(done, total);
        }
    }

    public record OcrJob(
            int index,
            int pageNo,
            PageRoute route,
            String nativeText,
            NativeTextQualityScorer.Quality quality,
            byte[] png) {}
}
