package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.minio.MinioProperties;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.http.Method;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 将异常页预览 PNG 上传 MinIO，返回预签名 URL。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class PagePreviewUploader {

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;
    private final OcrProperties ocrProperties;

    public RecognitionResult attachPreviews(String attachmentId, RecognitionResult recognition) {
        if (recognition == null) {
            return null;
        }
        if (!ocrProperties.isPagePreviewUploadEnabled()
                || recognition.getPages() == null
                || !StringUtils.hasText(attachmentId)) {
            return recognition;
        }
        Map<Integer, String> urls = new LinkedHashMap<>();
        List<RecognizedPage> updated = new ArrayList<>(recognition.getPages().size());
        for (RecognizedPage p : recognition.getPages()) {
            if (p.getStatus() != PageRecognizeStatus.UNREADABLE
                    || p.getPreviewPng() == null
                    || p.getPreviewPng().length == 0) {
                updated.add(p);
                continue;
            }
            try {
                String url = putPng(attachmentId, p.getPageNo(), p.getPreviewPng());
                urls.put(p.getPageNo(), url);
                updated.add(p.toBuilder()
                        .userHint(enrichHint(p.getUserHint(), url))
                        .previewPng(null)
                        .previewUrl(url)
                        .build());
            } catch (Exception e) {
                log.warn(
                        "页预览上传失败 attachmentId={}, pageNo={}, message={}",
                        attachmentId,
                        p.getPageNo(),
                        e.getMessage());
                updated.add(p);
            }
        }
        if (urls.isEmpty()) {
            return recognition;
        }
        return recognition.toBuilder()
                .pages(List.copyOf(updated))
                .pagePreviewUrls(Map.copyOf(urls))
                .build();
    }

    private static String enrichHint(String hint, String url) {
        String base = StringUtils.hasText(hint) ? hint : "请查看原件";
        return base + "；页预览：" + url;
    }

    private String putPng(String attachmentId, int pageNo, byte[] png) throws Exception {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String prefix = StringUtils.hasText(minioProperties.getAttachmentObjectPrefix())
                ? minioProperties.getAttachmentObjectPrefix().replaceAll("/+$", "")
                : "legal-attachments";
        String object = prefix + "/previews/" + date + "/" + attachmentId + "/p" + pageNo + ".png";
        minioClient.putObject(PutObjectArgs.builder()
                .bucket(minioProperties.getBucket())
                .object(object)
                .stream(new ByteArrayInputStream(png), png.length, -1)
                .contentType("image/png")
                .build());
        int expire = Math.max(60, ocrProperties.getPagePreviewUrlExpireSeconds());
        return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                .method(Method.GET)
                .bucket(minioProperties.getBucket())
                .object(object)
                .expiry(Math.min(expire, 7 * 24 * 3600), TimeUnit.SECONDS)
                .build());
    }
}
