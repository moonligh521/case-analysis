package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.DashScopeVisionOcrClient;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptContext;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.infra.ocr.PaddleAiStudioOcrClient;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 材料识别：按页 TEXT / IMAGE / HYBRID，digest 预算，UNREADABLE 可追溯。
 * <p>PDF：本地抽字与渲染串行；需 OCR 的页按 {@code pageParallelism} 并行调模型。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class MaterialRecognitionService {

    private final DashScopeVisionOcrClient visionOcrClient;
    private final PaddleAiStudioOcrClient paddleOcrClient;
    private final OcrProperties ocrProperties;
    private final MaterialRecognitionCacheService recognitionCache;
    private final PageOcrExecutor pageOcrExecutor;
    private final RecognizeJobLimiter recognizeJobLimiter;
    private final RecognitionMetrics recognitionMetrics;

    public RecognitionResult recognize(byte[] bytes, String fileName, String contentType) {
        return recognize(bytes, fileName, contentType, null, false);
    }

    public RecognitionResult recognize(
            byte[] bytes, String fileName, String contentType, BiConsumer<Integer, Integer> progress) {
        return recognize(bytes, fileName, contentType, progress, false);
    }

    /**
     * @param progress 可选进度回调 (donePages, totalPages)
     * @param forceRecognize true 时跳过 hash 缓存
     */
    public RecognitionResult recognize(
            byte[] bytes,
            String fileName,
            String contentType,
            BiConsumer<Integer, Integer> progress,
            boolean forceRecognize) {
        return recognizeJobLimiter.run(
                () -> doRecognize(bytes, fileName, contentType, progress, forceRecognize));
    }

    private RecognitionResult doRecognize(
            byte[] bytes,
            String fileName,
            String contentType,
            BiConsumer<Integer, Integer> progress,
            boolean forceRecognize) {
        long t0 = System.currentTimeMillis();
        String name = fileName == null ? "" : fileName;
        String ext = extension(name);
        String ct = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        String hash = sha256Hex(bytes);
        if (bytes == null || bytes.length == 0) {
            return stampElapsed(failed(name, hash, "文件为空"), t0, false);
        }
        if (!forceRecognize) {
            Optional<RecognitionResult> cached = recognitionCache.find(hash);
            if (cached.isPresent()) {
                RecognitionResult hit = cached.get();
                int total = Math.max(1, hit.getPageTotal());
                notifyProgress(progress, total, total);
                long elapsed = System.currentTimeMillis() - t0;
                recognitionMetrics.recordJob(
                        hit.getStatus(),
                        hit.getPageSuccess(),
                        hit.getUnreadablePages() == null ? 0 : hit.getUnreadablePages().size(),
                        elapsed,
                        true);
                return hit.toBuilder()
                        .fileName(name)
                        .contentHash(hash)
                        .ocrElapsedMs(elapsed)
                        .ocrCacheHit(true)
                        .build();
            }
        }
        try {
            RecognitionResult result;
            if (isImage(ext, ct)) {
                notifyProgress(progress, 0, 1);
                result = recognizeImageFile(bytes, name, hash, resolveImageMime(ext, ct));
                notifyProgress(progress, 1, 1);
            } else if ("pdf".equals(ext) || ct.contains("pdf")) {
                result = recognizePdf(bytes, name, hash, progress);
            } else {
                return stampElapsed(failed(name, hash, "请使用 DocumentTextExtractor 处理非 PDF/图片类型"), t0, false);
            }
            recognitionCache.put(result);
            recognitionMetrics.recordResult(result);
            long elapsed = System.currentTimeMillis() - t0;
            recognitionMetrics.recordJob(
                    result.getStatus(),
                    result.getPageSuccess(),
                    result.getUnreadablePages() == null ? 0 : result.getUnreadablePages().size(),
                    elapsed,
                    false);
            return stampElapsed(result, t0, false);
        } catch (Exception e) {
            log.warn("材料识别失败 fileName={}, message={}", name, e.getMessage());
            RecognitionResult fail = failed(name, hash, "识别失败：" + e.getMessage());
            recognitionMetrics.recordJob(
                    fail.getStatus(), 0, 0, System.currentTimeMillis() - t0, false);
            return stampElapsed(fail, t0, false);
        }
    }

    static RecognitionResult stampElapsed(RecognitionResult result, long startedAtMs, boolean cacheHit) {
        if (result == null) {
            return null;
        }
        return result.toBuilder()
                .ocrElapsedMs(Math.max(0L, System.currentTimeMillis() - startedAtMs))
                .ocrCacheHit(cacheHit)
                .build();
    }

    public RecognitionResult recognizePdf(byte[] bytes, String fileName) throws IOException {
        return recognizePdf(bytes, fileName == null ? "document.pdf" : fileName, sha256Hex(bytes), null);
    }

    private RecognitionResult recognizePdf(byte[] bytes, String fileName, String hash) throws IOException {
        return recognizePdf(bytes, fileName, hash, null);
    }

    private RecognitionResult recognizePdf(
            byte[] bytes, String fileName, String hash, BiConsumer<Integer, Integer> progress)
            throws IOException {
        if (paddleOcrClient != null && paddleOcrClient.isEnabled()) {
            return recognizePdfWithPaddle(bytes, fileName, hash, progress);
        }
        try (PDDocument doc = PDDocument.load(bytes)) {
            return recognizePdfDocument(doc, fileName, hash, 1,
                    Math.min(doc.getNumberOfPages(), Math.max(1, ocrProperties.getMaxPdfPages())), progress);
        }
    }

    /** 对象存储落地文件的页范围识别入口；不把整份 PDF 加载为 byte[]。 */
    public RecognitionResult recognizePdfFile(File source, String fileName, int pageFrom, int pageTo,
            BiConsumer<Integer, Integer> progress) throws IOException {
        if (source == null || !source.isFile()) throw new IllegalArgumentException("OCR 源文件不存在");
        try {
            return recognizeJobLimiter.run(() -> {
                try (PDDocument doc = PDDocument.load(source)) {
                    int total = doc.getNumberOfPages();
                    int from = Math.max(1, pageFrom);
                    int to = Math.min(total, Math.max(from, pageTo));
                    return recognizePdfDocument(doc, fileName, sha256Hex(source), from, to, progress);
                } catch (IOException e) { throw new IllegalStateException("读取 PDF 页段失败", e); }
            });
        } catch (IllegalStateException e) {
            if (e.getCause() instanceof IOException io) throw io;
            throw e;
        }
    }

    private RecognitionResult recognizePdfDocument(PDDocument doc, String fileName, String hash, int pageFrom, int pageTo,
            BiConsumer<Integer, Integer> progress) throws IOException {
            int total = doc.getNumberOfPages();
            int limit = pageTo - pageFrom + 1;
            boolean truncated = pageFrom != 1 || pageTo != total;
            PDFRenderer renderer = new PDFRenderer(doc);
            notifyProgress(progress, 0, limit);

            RecognizedPage[] slot = new RecognizedPage[limit];
            List<PageOcrExecutor.OcrJob> ocrJobs = new ArrayList<>();
            ConcurrentLinkedQueue<String> conflictNotes = new ConcurrentLinkedQueue<>();
            AtomicInteger done = new AtomicInteger(0);

            for (int i = 0; i < limit; i++) {
                int pageNo = pageFrom + i;
                String nativeText = extractPageText(doc, pageNo);
                NativeTextQualityScorer.Quality quality = NativeTextQualityScorer.score(
                        nativeText,
                        ocrProperties.getMinGoodPageChars(),
                        ocrProperties.getMinThinPageChars());
                switch (quality) {
                    case GOOD -> {
                        slot[i] = textPage(pageNo, nativeText, quality);
                        notifyProgress(progress, done.incrementAndGet(), limit);
                    }
                    case THIN, POOR, EMPTY -> {
                        if (!isOcrEnabled()) {
                            if (quality == NativeTextQualityScorer.Quality.THIN
                                    && StringUtils.hasText(nativeText)
                                    && NativeTextQualityScorer.countEffectiveChars(nativeText) >= 8) {
                                slot[i] = textPage(pageNo, nativeText, quality);
                            } else {
                                slot[i] = unreadable(
                                        pageNo,
                                        quality == NativeTextQualityScorer.Quality.THIN
                                                ? PageRoute.HYBRID
                                                : PageRoute.IMAGE,
                                        nativeText,
                                        quality,
                                        null,
                                        quality == NativeTextQualityScorer.Quality.THIN
                                                ? "未配置 OCR 且本页文字不足"
                                                : "未配置 OCR，无法识别扫描页");
                            }
                            notifyProgress(progress, done.incrementAndGet(), limit);
                            break;
                        }
                        byte[] png = renderPng(renderer, pageNo - 1);
                        PageRoute route = quality == NativeTextQualityScorer.Quality.THIN
                                ? PageRoute.HYBRID
                                : PageRoute.IMAGE;
                        ocrJobs.add(new PageOcrExecutor.OcrJob(i, pageNo, route, nativeText, quality, png));
                    }
                }
            }

            if (!ocrJobs.isEmpty()) {
                OcrPromptContext.run(fileName, limit, () -> {
                    pageOcrExecutor.runJobs(ocrJobs, slot, conflictNotes, progress, done, limit);
                    pageOcrExecutor.applyTargetedPatches(ocrJobs, slot, conflictNotes, limit);
                });
            }

            List<RecognizedPage> pages = new ArrayList<>(limit);
            for (RecognizedPage p : slot) {
                pages.add(p);
            }
            return assemble(fileName, hash, total, pages, truncated, new ArrayList<>(conflictNotes), "PDF");
    }

    /**
     * Paddle：整份 PDF 异步解析（按需页码），避免逐页上传 PNG。
     */
    private RecognitionResult recognizePdfWithPaddle(
            byte[] bytes, String fileName, String hash, BiConsumer<Integer, Integer> progress)
            throws IOException {
        try (PDDocument doc = PDDocument.load(bytes)) {
            int total = doc.getNumberOfPages();
            int maxPages = Math.max(1, ocrProperties.getMaxPdfPages());
            int limit = Math.min(total, maxPages);
            boolean truncated = total > limit;
            notifyProgress(progress, 0, limit);

            RecognizedPage[] slot = new RecognizedPage[limit];
            List<Integer> needOcr = new ArrayList<>();
            List<String> conflictNotes = new ArrayList<>();
            String[] nativeTexts = new String[limit];
            NativeTextQualityScorer.Quality[] qualities = new NativeTextQualityScorer.Quality[limit];

            for (int i = 0; i < limit; i++) {
                int pageNo = i + 1;
                String nativeText = extractPageText(doc, pageNo);
                NativeTextQualityScorer.Quality quality = NativeTextQualityScorer.score(
                        nativeText,
                        ocrProperties.getMinGoodPageChars(),
                        ocrProperties.getMinThinPageChars());
                nativeTexts[i] = nativeText;
                qualities[i] = quality;
                if (quality == NativeTextQualityScorer.Quality.GOOD) {
                    slot[i] = textPage(pageNo, nativeText, quality);
                } else {
                    needOcr.add(pageNo);
                }
            }

            Map<Integer, PaddleAiStudioOcrClient.ParsedPage> paddlePages = Map.of();
            if (!needOcr.isEmpty()) {
                paddlePages = paddleOcrClient.recognizePagesDetailed(
                        bytes,
                        fileName,
                        needOcr,
                        (done, tot) -> notifyProgress(progress, Math.min(done, limit), limit));
            }

            for (int pageNo : needOcr) {
                int i = pageNo - 1;
                String nativeText = nativeTexts[i];
                NativeTextQualityScorer.Quality quality = qualities[i];
                PageRoute route = quality == NativeTextQualityScorer.Quality.THIN
                        ? PageRoute.HYBRID
                        : PageRoute.IMAGE;
                PaddleAiStudioOcrClient.ParsedPage paddlePage = paddlePages.get(pageNo);
                String ocr = paddlePage == null || paddlePage.markdown() == null ? "" : paddlePage.markdown();
                if (paddlePage != null) {
                    ocr = OcrBlockTextRebuilder.preferBlocksOrMarkdown(
                            paddlePage.blocks(), ocr, ocrProperties.getUnreadableMinChars());
                }
                if (!hasEnoughOcr(ocr)
                        && visionOcrClient != null
                        && visionOcrClient.hasCredentials()
                        && StringUtils.hasText(ocrProperties.getFallbackModel())) {
                    try {
                        PDFRenderer renderer = new PDFRenderer(doc);
                        byte[] png = renderPng(renderer, i);
                        Optional<String> fb = visionOcrClient.recognizeImage(
                                png,
                                "image/png",
                                ocrProperties.getFallbackModel().trim(),
                                OcrPromptStrategy.DEFAULT);
                        if (fb.isPresent() && hasEnoughOcr(fb.get())) {
                            ocr = fb.get().trim();
                            conflictNotes.add("第" + pageNo + "页：Paddle 不足，已用 DashScope 兜底");
                        }
                    } catch (Exception e) {
                        log.warn("Paddle 页兜底失败 pageNo={}, msg={}", pageNo, e.getMessage());
                    }
                }
                if (!hasEnoughOcr(ocr)) {
                    if (quality == NativeTextQualityScorer.Quality.THIN
                            && StringUtils.hasText(nativeText)
                            && NativeTextQualityScorer.countEffectiveChars(nativeText) >= 8) {
                        slot[i] = textPage(pageNo, nativeText, quality);
                    } else {
                        slot[i] = unreadable(
                                pageNo,
                                route,
                                nativeText,
                                quality,
                                null,
                                "Paddle OCR 未提取到有效文字");
                    }
                    continue;
                }
                String merged = ocr;
                String ocrText = ocr;
                if (route == PageRoute.HYBRID) {
                    HybridTextMerger.MergeOutcome hy = HybridTextMerger.merge(nativeText, ocr);
                    if (hy.conflicts() != null) {
                        for (String c : hy.conflicts()) {
                            conflictNotes.add("第" + pageNo + "页：" + c);
                        }
                    }
                    merged = hy.mergedText();
                } else {
                    merged = OcrContentNormalizer.normalize(ocr);
                }
                if (!hasEnoughOcr(merged)) {
                    slot[i] = unreadable(pageNo, route, nativeText, quality, null, "合并后仍无有效文字");
                    continue;
                }
                PageLayoutAnalyzer.Guess layout = ocrProperties.isLayoutAwareEnabled()
                        ? PageLayoutAnalyzer.analyze(null, merged)
                        : new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.0);
                slot[i] = RecognizedPage.builder()
                        .pageNo(pageNo)
                        .route(route)
                        .status(PageRecognizeStatus.SUCCESS)
                        .nativeText(route == PageRoute.HYBRID
                                ? nativeText
                                : (quality == NativeTextQualityScorer.Quality.POOR ? "" : nativeText))
                        .ocrText(ocrText)
                        .mergedText(merged)
                        .nativeQuality(quality.name())
                        .ocrModel(ocrProperties.getModel())
                        .layoutKind(layout.kind())
                        .layoutConfidence(layout.confidence())
                        .recognizeStrategy(RecognizeStrategy.WHOLE_PAGE)
                        .fallbackUsed(false)
                        .blocks(paddlePage == null ? List.of() : paddlePage.blocks())
                        .ocrConfidence(averageRecognitionConfidence(paddlePage == null ? List.of() : paddlePage.blocks()))
                        .ocrEngine(paddlePage == null ? null : "paddle")
                        .build();
            }

            notifyProgress(progress, limit, limit);
            List<RecognizedPage> pages = new ArrayList<>(limit);
            for (RecognizedPage p : slot) {
                pages.add(p);
            }
            return assemble(fileName, hash, total, pages, truncated, conflictNotes, "PDF");
        }
    }

    private static Double averageRecognitionConfidence(List<OcrTextBlock> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return null;
        }
        return blocks.stream()
                .map(OcrTextBlock::getRecognitionConfidence)
                .filter(java.util.Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .average()
                .stream()
                .boxed()
                .findFirst()
                .orElse(null);
    }

    private boolean isOcrEnabled() {
        return ocrProperties.isEnabled()
                && ((paddleOcrClient != null && paddleOcrClient.isEnabled())
                || (visionOcrClient != null && visionOcrClient.isEnabled()));
    }

    private static void notifyProgress(BiConsumer<Integer, Integer> progress, int done, int total) {
        if (progress != null) {
            progress.accept(done, total);
        }
    }

    private RecognitionResult recognizeImageFile(byte[] bytes, String fileName, String hash, String mime) {
        if (!isOcrEnabled()) {
            return failed(fileName, hash, "未配置 OCR（Paddle / DashScope），无法识别图片");
        }
        PageLayoutAnalyzer.Guess layout = ocrProperties.isLayoutAwareEnabled()
                ? PageLayoutAnalyzer.analyze(bytes, null)
                : new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.0);
        OcrPromptStrategy strategy = ocrProperties.isLayoutAwareEnabled()
                ? PageLayoutAnalyzer.toPromptStrategy(layout.kind())
                : OcrPromptStrategy.DEFAULT;
        String text = pageOcrExecutor.runOcrWithFallback(bytes, mime, 1, strategy);
        List<RecognizedPage> pages = new ArrayList<>();
        String normalized = OcrContentNormalizer.normalize(text);
        if (!hasEnoughOcr(normalized)) {
            pages.add(RecognizedPage.builder()
                    .pageNo(1)
                    .route(PageRoute.IMAGE)
                    .status(PageRecognizeStatus.UNREADABLE)
                    .nativeText("")
                    .ocrText(text == null ? "" : text)
                    .mergedText("")
                    .nativeQuality("EMPTY")
                    .failReason("图像模糊或仅水印/无效文字，无法提取有效内容")
                    .userHint("请查看原件或上传更清晰图片；也可手动补充要点")
                    .previewPng(bytes)
                    .ocrModel(ocrProperties.getModel())
                    .layoutKind(layout.kind())
                    .layoutConfidence(layout.confidence())
                    .build());
        } else {
            pages.add(RecognizedPage.builder()
                    .pageNo(1)
                    .route(PageRoute.IMAGE)
                    .status(PageRecognizeStatus.SUCCESS)
                    .nativeText("")
                    .ocrText(text.trim())
                    .mergedText(normalized)
                    .nativeQuality("EMPTY")
                    .ocrModel(ocrProperties.getModel())
                    .layoutKind(layout.kind())
                    .layoutConfidence(layout.confidence())
                    .build());
        }
        return assemble(fileName, hash, 1, pages, false, List.of(), "IMAGE");
    }

    /** docx → 结构节 + 可选内嵌图 OCR */
    public RecognitionResult recognizeDocx(byte[] bytes, String fileName) {
        String name = fileName == null ? "document.docx" : fileName;
        String hash = sha256Hex(bytes);
        if (bytes == null || bytes.length == 0) {
            return failed(name, hash, "文件为空");
        }
        try (java.io.InputStream in = new java.io.ByteArrayInputStream(bytes);
                org.apache.poi.xwpf.usermodel.XWPFDocument doc =
                        new org.apache.poi.xwpf.usermodel.XWPFDocument(in)) {
            boolean imgOcr = ocrProperties.isWordEmbeddedImageOcrEnabled() && isOcrEnabled();
            OfficeWordSectionParser.ParseOutcome parsed = OfficeWordSectionParser.parse(
                    doc,
                    ocrProperties.getWordSectionMaxChars(),
                    ocrProperties.getWordSectionOverlapChars(),
                    imgOcr,
                    imgOcr
                            ? (pic, mime) -> pageOcrExecutor.runOcrWithFallback(
                                    pic, mime, 1, OcrPromptStrategy.PHOTO)
                            : null);
            return assembleFromSections(name, hash, "DOCX", parsed.sections(), parsed.warnings());
        } catch (Exception e) {
            log.warn("docx 识别失败 fileName={}, message={}", name, e.getMessage());
            return failed(name, hash, "Word 解析失败：" + e.getMessage());
        }
    }

    /** xlsx/xls → Sheet 节（xlsx 默认流式，避免大文件 XSSFWorkbook OOM） */
    public RecognitionResult recognizeSpreadsheet(byte[] bytes, String fileName, boolean xlsx) {
        String name = fileName == null ? (xlsx ? "workbook.xlsx" : "workbook.xls") : fileName;
        String hash = sha256Hex(bytes);
        if (bytes == null || bytes.length == 0) {
            return failed(name, hash, "文件为空");
        }
        try {
            SpreadsheetSectionParser.ParseOutcome parsed;
            if (xlsx && ocrProperties.isExcelStreamEnabled()) {
                try (java.io.InputStream in = new java.io.ByteArrayInputStream(bytes)) {
                    parsed = SpreadsheetStreamingXlsxParser.parse(in, ocrProperties);
                }
                if (parsed.sections().isEmpty()
                        && parsed.warnings().stream().anyMatch(w -> w != null && w.contains("流式解析失败"))
                        && bytes.length <= Math.max(1024L, ocrProperties.getExcelDomFallbackMaxBytes())) {
                    log.warn("xlsx 流式失败，回退 DOM fileName={} size={}", name, bytes.length);
                    parsed = parseWorkbookDom(bytes, true);
                }
            } else {
                parsed = parseWorkbookDom(bytes, xlsx);
            }
            return assembleFromSections(
                    name, hash, xlsx ? "XLSX" : "XLS", parsed.sections(), parsed.warnings());
        } catch (Exception e) {
            log.warn("Excel 识别失败 fileName={}, message={}", name, e.getMessage());
            return failed(name, hash, "Excel 解析失败：" + e.getMessage());
        }
    }

    private SpreadsheetSectionParser.ParseOutcome parseWorkbookDom(byte[] bytes, boolean xlsx)
            throws Exception {
        try (java.io.InputStream in = new java.io.ByteArrayInputStream(bytes);
                org.apache.poi.ss.usermodel.Workbook wb = xlsx
                        ? new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)
                        : new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            return SpreadsheetSectionParser.parse(wb, ocrProperties);
        }
    }

    /** txt / md */
    public RecognitionResult recognizePlain(byte[] bytes, String fileName, boolean markdown) {
        String name = fileName == null ? (markdown ? "note.md" : "note.txt") : fileName;
        String hash = sha256Hex(bytes);
        if (bytes == null || bytes.length == 0) {
            return failed(name, hash, "文件为空");
        }
        List<String> warnings = new ArrayList<>();
        String raw = decodePlain(bytes, warnings);
        int overlap = Math.max(80, ocrProperties.getPlainSectionOverlapChars());
        List<SectionDraft> sections = markdown
                ? PlainTextSectionSplitter.splitMarkdown(raw, ocrProperties.getPlainSectionChars(), overlap)
                : PlainTextSectionSplitter.splitTxt(raw, ocrProperties.getPlainSectionChars(), overlap);
        return assembleFromSections(name, hash, markdown ? "MD" : "TXT", sections, warnings);
    }

    private String decodePlain(byte[] bytes, List<String> warnings) {
        String utf8 = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        if (!ocrProperties.isPlainTryGbkFallback()) {
            return utf8;
        }
        long bad = utf8.chars().filter(c -> c == '\uFFFD').count();
        if (bad > Math.max(3, utf8.length() / 50)) {
            try {
                String gbk = new String(bytes, java.nio.charset.Charset.forName("GBK"));
                warnings.add("文本疑似非 UTF-8，已尝试 GBK 解码。");
                return gbk;
            } catch (Exception ignored) {
                return utf8;
            }
        }
        return utf8;
    }

    private RecognitionResult assembleFromSections(
            String fileName,
            String hash,
            String sourceFormat,
            List<SectionDraft> sections,
            List<String> extraWarnings) {
        List<RecognizedPage> pages = new ArrayList<>();
        if (sections != null) {
            int no = 1;
            for (SectionDraft s : sections) {
                if (s == null) {
                    continue;
                }
                String label = StringUtils.hasText(s.label()) ? s.label() : ("第" + no + "节");
                String body = s.text() == null ? "" : s.text();
                if (StringUtils.hasText(label)
                        && StringUtils.hasText(body)
                        && !body.startsWith(label)
                        && s.status() == PageRecognizeStatus.SUCCESS) {
                    body = label + "\n" + body;
                }
                pages.add(RecognizedPage.builder()
                        .pageNo(no++)
                        .route(s.route() == null ? PageRoute.TEXT : s.route())
                        .status(s.status() == null ? PageRecognizeStatus.SUCCESS : s.status())
                        .nativeText(s.status() == PageRecognizeStatus.SUCCESS ? (s.text() == null ? "" : s.text()) : "")
                        .ocrText(s.route() == PageRoute.IMAGE ? (s.text() == null ? "" : s.text()) : "")
                        .mergedText(s.status() == PageRecognizeStatus.SUCCESS ? body : "")
                        .nativeQuality(s.status() == PageRecognizeStatus.SUCCESS ? "GOOD" : "EMPTY")
                        .failReason(s.failReason())
                        .userHint(s.status() == PageRecognizeStatus.UNREADABLE ? "请打开原件核对本节或手动补充" : null)
                        .previewPng(s.previewPng())
                        .layoutKind(s.kind())
                        .layoutConfidence(0.7)
                        .recognizeStrategy(RecognizeStrategy.WHOLE_PAGE)
                        .fallbackUsed(false)
                        .build());
            }
        }
        List<String> notes = new ArrayList<>();
        if (extraWarnings != null) {
            notes.addAll(extraWarnings);
        }
        return assemble(fileName, hash, pages.size(), pages, false, notes, sourceFormat);
    }

    private RecognizedPage textPage(int pageNo, String nativeText, NativeTextQualityScorer.Quality quality) {
        return RecognizedPage.builder()
                .pageNo(pageNo)
                .route(PageRoute.TEXT)
                .status(PageRecognizeStatus.SUCCESS)
                .nativeText(nativeText)
                .ocrText("")
                .mergedText(nativeText.trim())
                .nativeQuality(quality.name())
                .build();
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

    private RecognitionResult assemble(
            String fileName,
            String hash,
            int pageTotal,
            List<RecognizedPage> pages,
            boolean truncated,
            List<String> conflictNotes,
            String sourceFormat) {
        // 空页 / 仅噪声：统一打成 UNREADABLE；PDF 长文字页语义切窗重叠
        List<RecognizedPage> finalized =
                PdfPlainTextWindowExpander.expand(reclassifyEmptyAsUnreadable(pages), ocrProperties);
        List<Integer> unreadable = new ArrayList<>();
        java.util.LinkedHashSet<Integer> successPages = new java.util.LinkedHashSet<>();
        for (RecognizedPage p : finalized) {
            if (p.getStatus() == PageRecognizeStatus.SUCCESS
                    && StringUtils.hasText(p.getMergedText())
                    && OcrContentNormalizer.isUseful(p.getMergedText(), ocrProperties.getUnreadableMinChars())) {
                successPages.add(p.getPageNo());
            } else if (p.getStatus() == PageRecognizeStatus.UNREADABLE) {
                unreadable.add(p.getPageNo());
            }
        }
        int success = successPages.size();
        unreadable = unreadable.stream().distinct().sorted().toList();
        // 可变 list 供后续
        unreadable = new ArrayList<>(unreadable);
        // 用户可见 warning 仅保留异常页原因；截断/缓存/专名变体/引擎兜底等只打日志，不下发卡片
        List<String> warnings = new ArrayList<>();
        if (!unreadable.isEmpty()) {
            warnings.add("【异常页】第 "
                    + joinPages(unreadable)
                    + " 页为空或未能识别出有效文字，已排除出摘要；请打开原件核对或手动补充。系统未编造这些页的内容。");
        }
        if (truncated) {
            log.info(
                    "PDF 页数截断 fileName={}, pageTotal={}, recognized={}, maxPdfPages={}",
                    fileName,
                    pageTotal,
                    pages.size(),
                    ocrProperties.getMaxPdfPages());
        }
        if (conflictNotes != null && !conflictNotes.isEmpty()) {
            log.debug("OCR conflictNotes fileName={}, notes={}", fileName, conflictNotes);
        }
        if (ocrProperties.isNameConsistencyHintEnabled()) {
            List<String> nameHints = NameConsistencyAnalyzer.hints(finalized);
            if (!nameHints.isEmpty()) {
                log.debug("专名一致性提示 fileName={}, hints={}", fileName, nameHints);
            }
        }

        DigestBuild digest = buildDigest(finalized, warnings, pageTotal, truncated);
        DocumentTextStitcher.StitchOutcome stitch = DocumentTextStitcher.stitch(finalized);
        RecognizeJobStatus status;
        if (success == 0 && !finalized.isEmpty()) {
            status = RecognizeJobStatus.FAILED;
        } else if (!unreadable.isEmpty() || truncated) {
            status = truncated && unreadable.isEmpty() && successPages.size() >= Math.max(1, pageTotal - (truncated ? 1 : 0))
                    ? RecognizeJobStatus.TRUNCATED
                    : RecognizeJobStatus.PARTIAL;
        } else {
            status = RecognizeJobStatus.SUCCESS;
        }
        if (success == 0 && finalized.isEmpty()) {
            status = RecognizeJobStatus.FAILED;
        }

        RecognitionResult base = RecognitionResult.builder()
                .fileName(fileName)
                .contentHash(hash)
                .status(status)
                .pageTotal(pageTotal)
                .pageSuccess(success)
                .unreadablePages(List.copyOf(unreadable))
                .warnings(List.copyOf(warnings))
                .pages(List.copyOf(finalized))
                .digest(digest.text())
                .digestTruncated(digest.truncated())
                .digestCharCount(digest.text().length())
                .digestStrategy(digest.strategy())
                .digestPriorityPageCount(digest.priorityPageCount())
                .digestIndexPageCount(digest.indexPageCount())
                // 对外主正文用轻清洗全文（剥分区内部标签）；digest 仅作速览/整理入模
                .textForLegacy(StringUtils.hasText(stitch.continuousText())
                        ? RecognitionDisplayText.stripInternalLabels(stitch.continuousText())
                        : digest.text())
                .sourceFormat(StringUtils.hasText(sourceFormat) ? sourceFormat : null)
                .continuousText(RecognitionDisplayText.stripInternalLabels(stitch.continuousText()))
                .stitchJoins(stitch.joins())
                .stitchHeadersStripped(stitch.headersStripped())
                .pipelineVersion(ocrProperties.getRecognizePipelineVersion())
                .conflicts(OcrResultReconciler.reconcile(finalized))
                .blocks(finalized.stream().filter(p -> p.getBlocks() != null).flatMap(p -> p.getBlocks().stream()).toList())
                .build();
        List<PageElement> elements = PageElementElevator.elevate(base);
        RecognitionResult withElements = base.toBuilder().elements(List.copyOf(elements))
                .legalFields(LegalFieldAnalyzer.analyze(finalized)).build();
        if (!ocrProperties.isChunkIndexEnabled()) {
            return withElements;
        }
        List<MaterialChunk> chunks = MaterialChunkIndexer.index(withElements, ocrProperties);
        return withElements.toBuilder().chunks(List.copyOf(chunks)).build();
    }

    /**
     * 将「看似成功但正规化后无有效字」的页改为 UNREADABLE，保证异常页码可对用户展示。
     */
    private List<RecognizedPage> reclassifyEmptyAsUnreadable(List<RecognizedPage> pages) {
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }
        List<RecognizedPage> out = new ArrayList<>(pages.size());
        for (RecognizedPage p : pages) {
            if (p.getStatus() != PageRecognizeStatus.SUCCESS) {
                out.add(p);
                continue;
            }
            String normalized = OcrContentNormalizer.normalize(p.getMergedText());
            if (OcrContentNormalizer.isUseful(normalized, ocrProperties.getUnreadableMinChars())) {
                if (!normalized.equals(p.getMergedText() == null ? "" : p.getMergedText().trim())) {
                    out.add(p.toBuilder()
                            .mergedText(normalized)
                            .build());
                } else {
                    out.add(p);
                }
                continue;
            }
            out.add(unreadable(
                    p.getPageNo(),
                    p.getRoute() == null ? PageRoute.IMAGE : p.getRoute(),
                    p.getNativeText(),
                    null,
                    p.getPreviewPng(),
                    "本页为空或识别结果无效（水印/噪声/无正文）"));
        }
        return out;
    }

    private DigestBuild buildDigest(
            List<RecognizedPage> pages, List<String> warnings, int pageTotal, boolean truncated) {
        PriorityDigestBuilder.DigestOutcome o =
                PriorityDigestBuilder.build(pages, warnings, pageTotal, truncated, ocrProperties);
        return new DigestBuild(
                o.text(),
                o.truncated(),
                o.strategy(),
                o.priorityPageCount(),
                o.indexPageCount());
    }

    private static String joinPages(List<Integer> pages) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(pages.get(i));
        }
        return sb.toString();
    }

    private static String extractPageText(PDDocument doc, int pageNo) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(pageNo);
        stripper.setEndPage(pageNo);
        String text = stripper.getText(doc);
        return text == null ? "" : text.trim();
    }

    private byte[] renderPng(PDFRenderer renderer, int zeroBasedIndex) throws IOException {
        float dpi = ocrProperties.getRenderDpi() <= 0 ? 144f : ocrProperties.getRenderDpi();
        BufferedImage image = renderer.renderImageWithDPI(zeroBasedIndex, dpi);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "png", baos);
        return baos.toByteArray();
    }

    private static RecognitionResult failed(String fileName, String hash, String message) {
        return RecognitionResult.builder()
                .fileName(fileName)
                .contentHash(hash)
                .status(RecognizeJobStatus.FAILED)
                .pageTotal(0)
                .pageSuccess(0)
                .unreadablePages(List.of())
                .warnings(List.of(message))
                .pages(List.of())
                .digest("")
                .digestTruncated(false)
                .digestCharCount(0)
                .digestStrategy("SEQUENTIAL")
                .digestPriorityPageCount(0)
                .digestIndexPageCount(0)
                .textForLegacy("")
                .schemaVersion("2.0")
                .build();
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes == null ? new byte[0] : bytes));
        } catch (Exception e) {
            return "";
        }
    }

    private static String sha256Hex(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) >= 0;) md.update(buffer, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) { throw new IllegalStateException("OCR 源文件哈希失败", e); }
    }

    static String extension(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "";
        }
        int i = fileName.lastIndexOf('.');
        if (i < 0 || i == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isImage(String ext, String contentType) {
        if (contentType.startsWith("image/")) {
            return true;
        }
        return switch (ext) {
            case "png", "jpg", "jpeg", "webp", "bmp", "gif", "tif", "tiff" -> true;
            default -> false;
        };
    }

    private static String resolveImageMime(String ext, String contentType) {
        if (StringUtils.hasText(contentType) && contentType.startsWith("image/")) {
            return contentType;
        }
        return switch (ext) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "webp" -> "image/webp";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            default -> "image/png";
        };
    }

    private record DigestBuild(
            String text,
            boolean truncated,
            String strategy,
            int priorityPageCount,
            int indexPageCount) {}
}
