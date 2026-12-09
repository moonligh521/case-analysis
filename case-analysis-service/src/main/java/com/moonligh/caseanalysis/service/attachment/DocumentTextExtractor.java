package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.MaterialRecognitionService;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizeJobStatus;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按文件类型抽取正文：全格式统一走 {@link MaterialRecognitionService} → RecognitionResult（可关回退扁平）。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class DocumentTextExtractor {

    private final MaterialRecognitionService materialRecognitionService;
    private final OcrProperties ocrProperties;

    public ExtractResult extract(byte[] bytes, String fileName, String contentType) {
        return extract(bytes, fileName, contentType, null, false);
    }

    public ExtractResult extract(
            byte[] bytes, String fileName, String contentType, BiConsumer<Integer, Integer> progress) {
        return extract(bytes, fileName, contentType, progress, false);
    }

    /**
     * @param progress 可选进度回调 (donePages, totalPages)，仅 PDF/图片识别路径有效
     * @param forceRecognize 跳过 hash 识别缓存
     */
    public ExtractResult extract(
            byte[] bytes,
            String fileName,
            String contentType,
            BiConsumer<Integer, Integer> progress,
            boolean forceRecognize) {
        if (bytes == null || bytes.length == 0) {
            return ExtractResult.failed("文件为空");
        }
        String name = fileName == null ? "" : fileName;
        String ext = extension(name);
        String ct = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);

        try {
            if (isImage(ext, ct) || "pdf".equals(ext) || ct.contains("pdf")) {
                return fromRecognition(
                        materialRecognitionService.recognize(bytes, name, ct, progress, forceRecognize));
            }
            boolean officeOn = ocrProperties == null || ocrProperties.isOfficeRecognitionEnabled();
            if ("txt".equals(ext) || "md".equals(ext) || ct.startsWith("text/")) {
                if (officeOn) {
                    return fromRecognition(materialRecognitionService.recognizePlain(bytes, name, "md".equals(ext)));
                }
                return ExtractResult.ok(new String(bytes, StandardCharsets.UTF_8));
            }
            if ("docx".equals(ext) || ct.contains("wordprocessingml")) {
                if (officeOn) {
                    return fromRecognition(materialRecognitionService.recognizeDocx(bytes, name));
                }
                return legacyDocx(bytes);
            }
            if ("doc".equals(ext)) {
                return ExtractResult.failed("暂不支持旧版 .doc，请另存为 .docx 后上传");
            }
            if ("xlsx".equals(ext) || ct.contains("spreadsheetml")) {
                if (officeOn) {
                    return fromRecognition(materialRecognitionService.recognizeSpreadsheet(bytes, name, true));
                }
                return legacyWorkbook(bytes, true);
            }
            if ("xls".equals(ext) || ct.contains("ms-excel")) {
                if (officeOn) {
                    return fromRecognition(materialRecognitionService.recognizeSpreadsheet(bytes, name, false));
                }
                return legacyWorkbook(bytes, false);
            }
            return ExtractResult.failed("暂不支持该文件类型：" + (StringUtils.hasText(ext) ? ext : ct));
        } catch (Exception ex) {
            log.warn("附件解析失败 fileName={}, message={}", name, ex.getMessage());
            return ExtractResult.failed("解析失败：" + ex.getMessage());
        }
    }

    private ExtractResult fromRecognition(RecognitionResult rec) {
        if (rec == null) {
            return ExtractResult.failed("识别结果为空");
        }
        String message = com.moonligh.caseanalysis.infra.docparse.RecognitionUserWarnings.join(rec.getWarnings());
        // 主返回：轻清洗全文；无全文时再回退摘要
        String text = com.moonligh.caseanalysis.infra.docparse.RecognitionDisplayText.primary(rec);
        if (rec.getStatus() == RecognizeJobStatus.FAILED || !StringUtils.hasText(text)) {
            String fail = StringUtils.hasText(message) ? message : "未能识别出可用文字，请查看原件或粘贴要点";
            return ExtractResult.failed(fail, rec);
        }
        return ExtractResult.ok(text, message, rec);
    }

    private ExtractResult legacyDocx(byte[] bytes) throws Exception {
        try (java.io.InputStream in = new java.io.ByteArrayInputStream(bytes);
                org.apache.poi.xwpf.usermodel.XWPFDocument doc =
                        new org.apache.poi.xwpf.usermodel.XWPFDocument(in);
                org.apache.poi.xwpf.extractor.XWPFWordExtractor extractor =
                        new org.apache.poi.xwpf.extractor.XWPFWordExtractor(doc)) {
            return ExtractResult.ok(extractor.getText());
        }
    }

    private ExtractResult legacyWorkbook(byte[] bytes, boolean xlsx) throws Exception {
        try (java.io.InputStream in = new java.io.ByteArrayInputStream(bytes);
                org.apache.poi.ss.usermodel.Workbook wb = xlsx
                        ? new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)
                        : new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            var parsed = com.moonligh.caseanalysis.infra.docparse.SpreadsheetSectionParser.parse(wb, ocrProperties);
            StringBuilder sb = new StringBuilder();
            for (var s : parsed.sections()) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(s.text());
            }
            return ExtractResult.ok(sb.toString());
        }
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
}
