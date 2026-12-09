package com.moonligh.caseanalysis.infra.docparse;

import java.util.StringJoiner;
import org.springframework.stereotype.Service;

/** 单次领取并执行一个 OCR 页段；调度器可安全地在多实例并发调用。 */
@Service
public class OcrShardWorker {
    private final LargeMaterialRuntimeRepository repository;
    private final ObjectStoragePdfOcrService objectStoragePdfOcrService;
    private final LargeMaterialRuntimeService largeMaterialRuntimeService;
    public OcrShardWorker(LargeMaterialRuntimeRepository repository, ObjectStoragePdfOcrService objectStoragePdfOcrService,
            LargeMaterialRuntimeService largeMaterialRuntimeService) {
        this.repository = repository; this.objectStoragePdfOcrService = objectStoragePdfOcrService; this.largeMaterialRuntimeService = largeMaterialRuntimeService;
    }
    public boolean runNext(String attachmentId, String fileName) {
        LargeMaterialRuntimeRepository.OcrShard shard = repository.claimOcrShard(attachmentId, 600);
        if (shard == null) return false;
        try {
            RecognitionResult result = objectStoragePdfOcrService.recognize(shard.storageKey(), fileName, shard.pageFrom(), shard.pageTo(), null);
            StringJoiner text = new StringJoiner("\n");
            for (RecognizedPage page : result.getPages()) text.add("【第" + page.getPageNo() + "页】\n" + (page.getMergedText() == null ? "" : page.getMergedText()));
            repository.upsertOcrSegment(attachmentId, shard.pageFrom(), shard.pageTo(), text.toString());
            largeMaterialRuntimeService.mapOcrSegments(attachmentId, fileName, result.getPageTotal());
            repository.finishOcrShard(shard.shardId(), null);
            return true;
        } catch (Exception e) {
            repository.finishOcrShard(shard.shardId(), e.getMessage());
            // 单页段失败不能饿死后续页段；FAILED 由恢复接口重新入队。
            return true;
        }
    }
}
