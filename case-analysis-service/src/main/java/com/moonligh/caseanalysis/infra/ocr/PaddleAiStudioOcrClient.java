package com.moonligh.caseanalysis.infra.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.docparse.BoundingBox;
import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import com.moonligh.caseanalysis.infra.ocr.Sha256Hex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 百度 AI Studio / PaddleOCR 官方异步文档解析 API。
 * <p>POST /api/v2/ocr/jobs → 轮询 → 下载 resultUrl.jsonUrl（jsonl）。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class PaddleAiStudioOcrClient implements PageOcrEngine {

    private final OcrProperties ocrProperties;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public boolean isProviderPaddle() {
        String p = trim(ocrProperties.getProvider());
        return "paddle".equalsIgnoreCase(p)
                || "paddleocr".equalsIgnoreCase(p)
                || "aistudio".equalsIgnoreCase(p);
    }

    public boolean isEnabled() {
        return ocrProperties.isEnabled() && isProviderPaddle() && hasCredentials();
    }

    /** 忽略当前 provider，供 DashScope 主识别时执行按需二读。 */
    public boolean hasCredentials() { return StringUtils.hasText(resolveToken()); }

    @Override public String engineCode() { return "paddle"; }
    @Override public boolean available() { return hasCredentials(); }
    @Override public OcrEngineCapabilities capabilities() { return OcrEngineCapabilities.builder()
            .tableStructure(true).sealRecognition(true).build(); }
    @Override public PageOcrResult recognize(OcrRequest request) {
        long started = System.currentTimeMillis();
        ParsedPage parsed = recognizeDetailedImage(request.getImage(), request.getMimeType());
        Optional<String> text = Optional.ofNullable(parsed).map(ParsedPage::markdown).filter(StringUtils::hasText);
        return PageOcrResult.builder().engine(engineCode()).model(resolveModel())
                .status(text.isPresent() ? OcrRunStatus.SUCCESS : OcrRunStatus.EMPTY)
                .rawText(text.orElse("")).markdown(text.orElse(""))
                .blocks(parsed == null ? List.of() : parsed.blocks())
                .engineConfidence(parsed == null ? null : averageConfidence(parsed.blocks()))
                .elapsedMs(System.currentTimeMillis() - started)
                .warnings(List.of()).build();
    }

    private static Double averageConfidence(List<OcrTextBlock> blocks){
        if(blocks==null)return null;return blocks.stream().map(OcrTextBlock::getRecognitionConfidence)
                .filter(java.util.Objects::nonNull).mapToDouble(Double::doubleValue).average().stream().boxed().findFirst().orElse(null);
    }

    private ParsedPage recognizeDetailedImage(byte[] bytes,String mimeType){
        if(bytes==null||bytes.length==0||!hasCredentials())return null;
        String name="ocr."+extensionFromMime(mimeType);String job=submitJob(bytes,name,"1");
        String url=pollUntilDone(job,null,1);List<ParsedPage> pages=downloadParsedPages(url);
        return pages.isEmpty()?null:pages.get(0);
    }

    public String resolveToken() {
        OcrProperties.Paddle paddle = ocrProperties.getPaddle();
        if (paddle != null && StringUtils.hasText(paddle.getAccessToken())) {
            return paddle.getAccessToken().trim();
        }
        for (String key : List.of(
                "AISTUDIO_ACCESS_TOKEN",
                "PADDLEOCR_MCP_AISTUDIO_ACCESS_TOKEN",
                "PADDLEOCR_ACCESS_TOKEN")) {
            String v = System.getenv(key);
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return "";
    }

    public String resolveModel() {
        return resolvePaddleModel(ocrProperties);
    }

    /**
     * Paddle 任务模型：优先 paddle.model；根 model 若是 qwen/vl 多模态名则回退默认 Paddle 模型。
     */
    public static String resolvePaddleModel(OcrProperties props) {
        if (props == null) {
            return "PaddleOCR-VL-1.6";
        }
        OcrProperties.Paddle paddle = props.getPaddle();
        if (paddle != null && StringUtils.hasText(paddle.getModel())) {
            String m = paddle.getModel().trim();
            if (!looksLikeDashScopeVisionModel(m)) {
                return m;
            }
        }
        String root = props.getModel();
        if (StringUtils.hasText(root) && !looksLikeDashScopeVisionModel(root)) {
            return root.trim();
        }
        return "PaddleOCR-VL-1.6";
    }

    static boolean looksLikeDashScopeVisionModel(String model) {
        if (!StringUtils.hasText(model)) {
            return false;
        }
        String m = model.trim().toLowerCase();
        return m.startsWith("qwen") || m.contains("vl-max") || m.contains("vl-plus");
    }

    /**
     * 按页码范围解析 PDF/图片文件，返回「文件内第 N 页」→ Markdown 文本。
     * pageNos 为 1-based；为空则按 1..maxPagesPerJob。
     */
    public Map<Integer, String> recognizePages(
            byte[] fileBytes,
            String fileName,
            List<Integer> pageNos,
            BiConsumer<Integer, Integer> progress) {
        Map<Integer, ParsedPage> detailed = recognizePagesDetailed(fileBytes, fileName, pageNos, progress);
        Map<Integer, String> out = new LinkedHashMap<>();
        detailed.forEach((pageNo, page) -> out.put(pageNo, page.markdown() == null ? "" : page.markdown()));
        return out;
    }

    /**
     * 与 {@link #recognizePages(byte[], String, List, BiConsumer)} 相同，但保留服务端返回的版面块、坐标和置信度。
     * PDF 批量 OCR 必须走此方法，避免在 Markdown 扁平化时丢失表格重建与证据定位所需的元数据。
     */
    public Map<Integer, ParsedPage> recognizePagesDetailed(
            byte[] fileBytes,
            String fileName,
            List<Integer> pageNos,
            BiConsumer<Integer, Integer> progress) {
        if (fileBytes == null || fileBytes.length == 0) {
            return Map.of();
        }
        if (!isEnabled()) {
            log.warn("Paddle OCR 未启用：检查 legal-ai.ocr.provider 与 paddle.access-token");
            return Map.of();
        }
        List<Integer> pages = normalizePageNos(pageNos);
        if (pages.isEmpty()) {
            return Map.of();
        }
        OcrProperties.Paddle paddle = ocrProperties.getPaddle();
        int maxPerJob = Math.max(1, paddle == null ? 100 : paddle.getMaxPagesPerJob());
        Map<Integer, ParsedPage> out = new LinkedHashMap<>();
        int cursor = 0;
        while (cursor < pages.size()) {
            int end = Math.min(cursor + maxPerJob, pages.size());
            List<Integer> batch = pages.subList(cursor, end);
            String ranges = toPageRanges(batch);
            log.info(
                    "Paddle OCR 提交 file={}, model={}, pageRanges={}, bytes={}",
                    fileName,
                    resolveModel(),
                    ranges,
                    fileBytes.length);
            List<ParsedPage> parsedPages = submitAndCollectDetailed(fileBytes, fileName, ranges, progress, batch.size());
            for (int i = 0; i < batch.size() && i < parsedPages.size(); i++) {
                out.put(batch.get(i), parsedPages.get(i));
            }
            if (parsedPages.size() < batch.size()) {
                log.warn(
                        "Paddle OCR 返回页数不足 expect={}, actual={}, ranges={}",
                        batch.size(),
                        parsedPages.size(),
                        ranges);
            }
            cursor = end;
        }
        return out;
    }

    public Optional<String> recognizeImage(byte[] imageBytes, String mimeType) {
        if (imageBytes == null || imageBytes.length == 0) {
            return Optional.empty();
        }
        String name = "ocr." + extensionFromMime(mimeType);
        Map<Integer, String> pages = recognizePages(imageBytes, name, List.of(1), null);
        String text = pages.get(1);
        if (!StringUtils.hasText(text)) {
            return Optional.empty();
        }
        return Optional.of(text.trim());
    }

    List<String> submitAndCollect(
            byte[] fileBytes,
            String fileName,
            String pageRanges,
            BiConsumer<Integer, Integer> progress,
            int expectedPages) {
        return submitAndCollectDetailed(fileBytes, fileName, pageRanges, progress, expectedPages).stream()
                .map(ParsedPage::markdown)
                .toList();
    }

    List<ParsedPage> submitAndCollectDetailed(
            byte[] fileBytes,
            String fileName,
            String pageRanges,
            BiConsumer<Integer, Integer> progress,
            int expectedPages) {
        String jobId = submitJob(fileBytes, fileName, pageRanges);
        String jsonlUrl = pollUntilDone(jobId, progress, expectedPages);
        return downloadParsedPages(jsonlUrl);
    }

    String submitJob(byte[] fileBytes, String fileName, String pageRanges) {
        OcrProperties.Paddle paddle = ocrProperties.getPaddle();
        String jobUrl = paddle != null && StringUtils.hasText(paddle.getJobUrl())
                ? paddle.getJobUrl().trim()
                : "https://paddleocr.aistudio-app.com/api/v2/ocr/jobs";
        int reqTimeout = paddle == null ? 120 : Math.max(30, paddle.getRequestTimeoutSeconds());
        String boundary = "----PaddleBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] body = buildMultipart(boundary, fileBytes, fileName, resolveModel(), pageRanges, optionalPayloadJson());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(jobUrl))
                .timeout(Duration.ofSeconds(reqTimeout))
                .header("Authorization", "bearer " + resolveToken())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept-Encoding", "gzip, deflate, br")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        try {
            HttpResponse<String> resp =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                throw new IllegalStateException(
                        "Paddle 提交失败 HTTP " + resp.statusCode() + ": " + truncate(resp.body()));
            }
            JsonNode root = objectMapper.readTree(resp.body());
            String jobId = textAt(root, "data", "jobId");
            if (!StringUtils.hasText(jobId)) {
                throw new IllegalStateException("Paddle 响应无 jobId: " + truncate(resp.body()));
            }
            return jobId;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Paddle 提交异常: " + e.getMessage(), e);
        }
    }

    String pollUntilDone(String jobId, BiConsumer<Integer, Integer> progress, int expectedPages) {
        OcrProperties.Paddle paddle = ocrProperties.getPaddle();
        String jobUrl = paddle != null && StringUtils.hasText(paddle.getJobUrl())
                ? paddle.getJobUrl().trim()
                : "https://paddleocr.aistudio-app.com/api/v2/ocr/jobs";
        int pollMs = paddle == null ? 5000 : Math.max(1000, paddle.getPollIntervalMs());
        long deadline = System.currentTimeMillis()
                + (paddle == null ? 1800L : Math.max(60, paddle.getPollTimeoutSeconds())) * 1000L;
        int reqTimeout = paddle == null ? 120 : Math.max(30, paddle.getRequestTimeoutSeconds());

        while (System.currentTimeMillis() < deadline) {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(jobUrl + "/" + jobId))
                    .timeout(Duration.ofSeconds(reqTimeout))
                    .header("Authorization", "bearer " + resolveToken())
                    .GET()
                    .build();
            try {
                HttpResponse<String> resp =
                        httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200) {
                    throw new IllegalStateException(
                            "Paddle 查询失败 HTTP " + resp.statusCode() + ": " + truncate(resp.body()));
                }
                JsonNode data = objectMapper.readTree(resp.body()).path("data");
                String state = data.path("state").asText("");
                JsonNode progressNode = data.path("extractProgress");
                int extracted = progressNode.path("extractedPages").asInt(0);
                int total = progressNode.path("totalPages").asInt(expectedPages);
                if (progress != null && total > 0) {
                    progress.accept(Math.min(extracted, total), total);
                }
                if ("pending".equalsIgnoreCase(state)) {
                    log.debug("Paddle job pending id={}", jobId);
                } else if ("running".equalsIgnoreCase(state)) {
                    log.info("Paddle job running id={} {}/{}", jobId, extracted, total);
                } else if ("done".equalsIgnoreCase(state)) {
                    String jsonUrl = data.path("resultUrl").path("jsonUrl").asText("");
                    if (!StringUtils.hasText(jsonUrl)) {
                        throw new IllegalStateException("Paddle done 但无 jsonUrl, jobId=" + jobId);
                    }
                    log.info(
                            "Paddle job done id={} extracted={} start={} end={}",
                            jobId,
                            extracted,
                            progressNode.path("startTime").asText(""),
                            progressNode.path("endTime").asText(""));
                    return jsonUrl;
                } else if ("failed".equalsIgnoreCase(state)) {
                    throw new IllegalStateException(
                            "Paddle 任务失败: " + data.path("errorMsg").asText("unknown"));
                } else {
                    log.warn("Paddle job 未知状态 state={} id={}", state, jobId);
                }
            } catch (IllegalStateException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Paddle 轮询被中断", e);
            } catch (Exception e) {
                throw new IllegalStateException("Paddle 轮询异常: " + e.getMessage(), e);
            }
            sleep(pollMs);
        }
        throw new IllegalStateException("Paddle 轮询超时 jobId=" + jobId);
    }

    List<String> downloadMarkdownPages(String jsonlUrl) {
        // BOS 预签名 URL 对 query 编码敏感：java.net.http 可能改写 %2F 导致 SignatureDoesNotMatch。
        // 这里用 URLConnection 按原始字符串拉取。
        try {
            String body = downloadUrlRaw(jsonlUrl);
            return parseMarkdownPages(body);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Paddle 下载结果异常: " + e.getMessage(), e);
        }
    }

    List<ParsedPage> downloadParsedPages(String jsonlUrl) {
        try { return parseDetailedPages(downloadUrlRaw(jsonlUrl)); }
        catch(Exception e){throw new IllegalStateException("Paddle 下载详细结果异常: "+e.getMessage(),e);}
    }

    static String downloadUrlRaw(String url) throws Exception {
        java.net.HttpURLConnection conn =
                (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(180_000);
        conn.setRequestProperty("Accept", "*/*");
        int code = conn.getResponseCode();
        java.io.InputStream stream =
                code >= 400
                        ? (conn.getErrorStream() == null ? conn.getInputStream() : conn.getErrorStream())
                        : conn.getInputStream();
        String body;
        try (java.io.InputStream in = stream) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (code != 200) {
            throw new IllegalStateException("Paddle 下载结果失败 HTTP " + code + ": " + truncate(body));
        }
        return body;
    }

    static List<String> parseMarkdownPages(String jsonl) {
        return parseDetailedPages(jsonl).stream().map(ParsedPage::markdown).toList();
    }

    static List<ParsedPage> parseDetailedPages(String jsonl) {
        List<ParsedPage> pages = new ArrayList<>();
        if (!StringUtils.hasText(jsonl)) return pages;
        ObjectMapper mapper = new ObjectMapper(); int pageNo=0;
        for (String line : jsonl.split("\n")) {
            String trimmed = line.trim(); if (trimmed.isEmpty()) continue;
            try {
                JsonNode root=mapper.readTree(trimmed);JsonNode layouts=root.path("result").path("layoutParsingResults");
                if(!layouts.isArray())continue;
                for(JsonNode item:layouts){pageNo++;String markdown=item.path("markdown").path("text").asText("");
                    int width=firstInt(item,"page_width","width","pageWidth"),height=firstInt(item,"page_height","height","pageHeight");
                    JsonNode blocks=firstArray(item,"parsing_res_list","parsingResList","blocks");List<OcrTextBlock> parsed=new ArrayList<>();int order=0;
                    if(blocks!=null)for(JsonNode b:blocks){String text=firstText(b,"block_content","blockContent","text","content");if(!StringUtils.hasText(text))continue;
                        BoundingBox box=parseBox(firstArray(b,"block_bbox","blockBbox","bbox"),width,height);
                        Double score=firstDouble(b,"score","confidence","rec_score");
                        parsed.add(OcrTextBlock.builder().blockId("p"+pageNo+"_b"+(++order)).pageNo(pageNo)
                                .type(firstText(b,"block_label","blockLabel","type")).rawText(text)
                                .normalizedText(text.trim()).bbox(box).recognitionConfidence(score)
                                .readingOrder(order).engine("paddle").model("PaddleOCR")
                                .textHash(Sha256Hex.of(text.getBytes(StandardCharsets.UTF_8))).build());}
                    pages.add(new ParsedPage(markdown,List.copyOf(parsed),width,height));}
            }catch(Exception e){log.warn("Paddle jsonl 行解析失败: {}",e.getMessage());}
        }return pages;
    }

    private static JsonNode firstArray(JsonNode node,String...names){for(String n:names){JsonNode v=node.path(n);if(v.isArray())return v;}return null;}
    private static String firstText(JsonNode node,String...names){for(String n:names){JsonNode v=node.path(n);if(v.isTextual())return v.asText();}return "";}
    private static int firstInt(JsonNode node,String...names){for(String n:names){JsonNode v=node.path(n);if(v.isNumber())return v.asInt();}return 0;}
    private static Double firstDouble(JsonNode node,String...names){for(String n:names){JsonNode v=node.path(n);if(v.isNumber())return v.asDouble();}return null;}
    private static BoundingBox parseBox(JsonNode b,int width,int height){if(b==null||b.size()<4)return null;double x1=b.get(0).asDouble(),y1=b.get(1).asDouble(),x2=b.get(2).asDouble(),y2=b.get(3).asDouble();
        return BoundingBox.builder().x(x1).y(y1).width(Math.max(0,x2-x1)).height(Math.max(0,y2-y1)).pageWidth(width).pageHeight(height).build();}

    public record ParsedPage(String markdown, List<OcrTextBlock> blocks, int width, int height) {}

    private static List<String> legacyParseMarkdownPages(String jsonl) {
        List<String> pages = new ArrayList<>();
        if (!StringUtils.hasText(jsonl)) {
            return pages;
        }
        ObjectMapper mapper = new ObjectMapper();
        for (String line : jsonl.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                JsonNode root = mapper.readTree(trimmed);
                JsonNode layouts = root.path("result").path("layoutParsingResults");
                if (layouts.isArray()) {
                    for (JsonNode item : layouts) {
                        pages.add(item.path("markdown").path("text").asText(""));
                    }
                }
            } catch (Exception e) {
                log.warn("Paddle jsonl 行解析失败: {}", e.getMessage());
            }
        }
        return pages;
    }

    static String toPageRanges(List<Integer> pageNos) {
        if (pageNos == null || pageNos.isEmpty()) {
            return "1";
        }
        List<Integer> sorted = normalizePageNos(pageNos);
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < sorted.size()) {
            int start = sorted.get(i);
            int end = start;
            while (i + 1 < sorted.size() && sorted.get(i + 1) == end + 1) {
                i++;
                end = sorted.get(i);
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            if (start == end) {
                sb.append(start);
            } else {
                sb.append(start).append('-').append(end);
            }
            i++;
        }
        return sb.toString();
    }

    private static List<Integer> normalizePageNos(List<Integer> pageNos) {
        if (pageNos == null || pageNos.isEmpty()) {
            return List.of();
        }
        return pageNos.stream()
                .filter(n -> n != null && n > 0)
                .distinct()
                .sorted()
                .toList();
    }

    private String optionalPayloadJson() {
        OcrProperties.Paddle p = ocrProperties.getPaddle();
        boolean orient = p != null && p.isUseDocOrientationClassify();
        boolean unwarp = p != null && p.isUseDocUnwarping();
        boolean chart = p != null && p.isUseChartRecognition();
        boolean seal = p == null || p.isUseSealRecognition();
        boolean layout = p == null || p.isUseLayoutDetection();
        return "{"
                + "\"useDocOrientationClassify\":"
                + orient
                + ",\"useDocUnwarping\":"
                + unwarp
                + ",\"useChartRecognition\":"
                + chart
                + ",\"useSealRecognition\":"
                + seal
                + ",\"useLayoutDetection\":"
                + layout
                + ",\"temperature\":0.0"
                + "}";
    }

    private byte[] buildMultipart(
            String boundary,
            byte[] fileBytes,
            String fileName,
            String model,
            String pageRanges,
            String optionalPayload) {
        String safeName = StringUtils.hasText(fileName) ? fileName : "document.pdf";
        StringBuilder head = new StringBuilder();
        appendField(head, boundary, "model", model);
        appendField(head, boundary, "optionalPayload", optionalPayload);
        if (StringUtils.hasText(pageRanges)) {
            appendField(head, boundary, "pageRanges", pageRanges);
        }
        head.append("--")
                .append(boundary)
                .append("\r\n")
                .append("Content-Disposition: form-data; name=\"file\"; filename=\"")
                .append(safeName.replace("\"", ""))
                .append("\"\r\n")
                .append("Content-Type: application/octet-stream\r\n\r\n");
        byte[] headBytes = head.toString().getBytes(StandardCharsets.UTF_8);
        byte[] tailBytes = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] all = new byte[headBytes.length + fileBytes.length + tailBytes.length];
        System.arraycopy(headBytes, 0, all, 0, headBytes.length);
        System.arraycopy(fileBytes, 0, all, headBytes.length, fileBytes.length);
        System.arraycopy(tailBytes, 0, all, headBytes.length + fileBytes.length, tailBytes.length);
        return all;
    }

    private static void appendField(StringBuilder sb, String boundary, String name, String value) {
        sb.append("--")
                .append(boundary)
                .append("\r\n")
                .append("Content-Disposition: form-data; name=\"")
                .append(name)
                .append("\"\r\n\r\n")
                .append(value == null ? "" : value)
                .append("\r\n");
    }

    private static String textAt(JsonNode root, String... path) {
        JsonNode n = root;
        for (String p : path) {
            if (n == null) {
                return "";
            }
            n = n.path(p);
        }
        return n == null || n.isMissingNode() ? "" : n.asText("");
    }

    private static void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }

    private static String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 800 ? s : s.substring(0, 800);
    }

    private static String extensionFromMime(String mime) {
        String m = mime == null ? "" : mime.toLowerCase();
        if (m.contains("jpeg") || m.contains("jpg")) {
            return "jpg";
        }
        if (m.contains("png")) {
            return "png";
        }
        if (m.contains("webp")) {
            return "webp";
        }
        if (m.contains("pdf")) {
            return "pdf";
        }
        return "png";
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
