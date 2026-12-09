package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.infra.docparse.MaterialRecognitionCacheService;
import com.moonligh.caseanalysis.infra.docparse.RecognitionDisplayText;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import java.util.Optional;
import org.springframework.util.StringUtils;

/**
 * 当 JVM 会话丢失 recognition 时，按 contentHash 从 MySQL 识别缓存回填（P1）。
 */
public final class AttachmentRecognitionHydrator {

    private AttachmentRecognitionHydrator() {}

    /**
     * @return true 若完成回填
     */
    public static boolean hydrate(AttachmentRecord record, MaterialRecognitionCacheService cache) {
        if (record == null || record.getRecognition() != null) {
            return false;
        }
        if (cache == null || !cache.isEnabled() || !StringUtils.hasText(record.getContentHash())) {
            return false;
        }
        Optional<RecognitionResult> hit = cache.find(record.getContentHash().trim());
        if (hit.isEmpty()) {
            return false;
        }
        RecognitionResult rec = hit.get();
        record.setRecognition(rec);
        if (!StringUtils.hasText(record.getPolishedText())) {
            String primary = RecognitionDisplayText.primary(rec);
            if (StringUtils.hasText(primary)) {
                record.setPolishedText(primary);
            }
        }
        if (record.getPagePreviewUrls() == null && rec.getPagePreviewUrls() != null) {
            record.setPagePreviewUrls(rec.getPagePreviewUrls());
        }
        if (!StringUtils.hasText(record.getDigestStrategy())) {
            record.setDigestStrategy(rec.getDigestStrategy());
        }
        if (record.getDigestPriorityPageCount() == null) {
            record.setDigestPriorityPageCount(rec.getDigestPriorityPageCount());
        }
        if (record.getDigestIndexPageCount() == null) {
            record.setDigestIndexPageCount(rec.getDigestIndexPageCount());
        }
        if (record.getRecognizeTotalPages() == null && rec.getPageTotal() > 0) {
            record.setRecognizeTotalPages(rec.getPageTotal());
            record.setRecognizeDonePages(rec.getPageSuccess());
        }
        return true;
    }
}
