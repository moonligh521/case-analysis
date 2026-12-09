package com.moonligh.caseanalysis.infra.export;

import com.moonligh.caseanalysis.infra.minio.MinioProperties;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.http.Method;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 把案情成果写成 Word，上传到对象存储并给出下载链接。 */
@Log4j2
@Service
@RequiredArgsConstructor
public class ExportStorageService implements DocxExportPort {

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;

    @Override
    public DocxExportResult exportAndPresign(String content, String fileName) {
        if (!StringUtils.hasText(content)) {
            throw new IllegalArgumentException("导出内容不能为空");
        }
        if (!StringUtils.hasText(fileName)) {
            throw new IllegalArgumentException("导出文件名不能为空");
        }
        String downloadName = fileName.trim();
        byte[] bytes = toDocxBytes(content);
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String prefix = StringUtils.hasText(minioProperties.getExportObjectPrefix())
                ? minioProperties.getExportObjectPrefix().replaceAll("/+$", "")
                : "legal-exports";
        String storageKey = prefix + "/" + date + "/" + UUID.randomUUID().toString().replace("-", "") + ".docx";
        long expireSeconds = Math.max(60L, minioProperties.getPresignExpireSeconds());
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(minioProperties.getBucket())
                    .object(storageKey)
                    .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                    .contentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                    .build());
            Map<String, String> reqParams = new HashMap<>();
            reqParams.put("response-content-disposition", contentDisposition(downloadName));
            String url = minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(minioProperties.getBucket())
                    .object(storageKey)
                    .expiry((int) Math.min(expireSeconds, Integer.MAX_VALUE), TimeUnit.SECONDS)
                    .extraQueryParams(reqParams)
                    .build());
            return new DocxExportResult(storageKey, downloadName, url, expireSeconds);
        } catch (Exception ex) {
            throw new IllegalStateException("Word 上传或生成下载链接失败：" + ex.getMessage(), ex);
        }
    }

    private static byte[] toDocxBytes(String content) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (String line : content.split("\\R", -1)) {
                XWPFParagraph paragraph = document.createParagraph();
                paragraph.createRun().setText(line);
            }
            document.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("生成 Word 失败：" + ex.getMessage(), ex);
        }
    }

    private static String contentDisposition(String fileName) {
        String ascii = "document-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".docx";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }
}
