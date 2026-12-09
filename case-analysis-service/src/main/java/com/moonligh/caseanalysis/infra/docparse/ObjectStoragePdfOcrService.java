package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.minio.MinioProperties;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** MinIO 对象到 OCR 页段的桥接；对象只落临时文件，绝不 readAllBytes。 */
@Service
@RequiredArgsConstructor
public class ObjectStoragePdfOcrService {
    private final MinioClient minioClient;
    private final MinioProperties minioProperties;
    private final MaterialRecognitionService recognitionService;

    public RecognitionResult recognize(String storageKey, String fileName, int pageFrom, int pageTo,
            BiConsumer<Integer, Integer> progress) {
        Path temp = null;
        try {
            temp = Files.createTempFile("legal-ai-ocr-", ".pdf");
            try (InputStream input = minioClient.getObject(GetObjectArgs.builder().bucket(minioProperties.getBucket()).object(storageKey).build())) {
                Files.copy(input, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return recognitionService.recognizePdfFile(temp.toFile(), fileName, pageFrom, pageTo, progress);
        } catch (Exception e) {
            throw new IllegalStateException("对象存储 PDF 页段 OCR 失败", e);
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (Exception ignored) { }
        }
    }

    public int pageCount(String storageKey) {
        Path temp = null;
        try {
            temp = Files.createTempFile("legal-ai-ocr-count-", ".pdf");
            try (InputStream input = minioClient.getObject(GetObjectArgs.builder().bucket(minioProperties.getBucket()).object(storageKey).build())) {
                Files.copy(input, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.pdmodel.PDDocument.load(temp.toFile())) { return pdf.getNumberOfPages(); }
        } catch (Exception e) { throw new IllegalStateException("读取 PDF 页数失败", e); }
        finally { if (temp != null) try { Files.deleteIfExists(temp); } catch (Exception ignored) { } }
    }
}
