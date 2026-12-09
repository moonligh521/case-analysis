package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.req.CauseSearchReq;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseCatalog;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseEntry;
import com.moonligh.caseanalysis.infra.docparse.RecognitionMetrics;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.attachment.ResumableMaterialUploadService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisRevisionLayer;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisWriteActionCoordinator;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 案情分析材料与案由接口（与会话编排分离，前缀同为 {@code /legal-ai/cases}）。
 */
@RestController
@RequestMapping("/legal-ai/cases")
@RequiredArgsConstructor
public class CaseAnalysisController {

    private final ObjectProvider<CaseCauseCatalog> caseCauseCatalog;
    private final AttachmentService attachmentService;
    private final RecognitionMetrics recognitionMetrics;
    private final ResumableMaterialUploadService resumableMaterialUploadService;
    private final CaseAnalysisWriteActionCoordinator writeCoordinator;
    private final CaseAnalysisSupport caseAnalysisSupport;

    @PostMapping(value = "/attachments/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AttachmentUploadRes uploadEvidence(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "forceRecognize", required = false, defaultValue = "false")
                    boolean forceRecognize) {
        return attachmentService.uploadAndRecognize(file, forceRecognize);
    }

    @PostMapping("/attachments/upload-sessions")
    public Map<String, Object> createUploadSession(@RequestBody Map<String, Object> body) {
        return resumableMaterialUploadService.create(
                String.valueOf(body.get("fileName")),
                String.valueOf(body.getOrDefault("contentType", "application/octet-stream")),
                ((Number) body.get("totalParts")).intValue(),
                ((Number) body.get("totalBytes")).longValue());
    }

    @PostMapping(value = "/attachments/upload-sessions/part", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadPart(
            @RequestParam String uploadId,
            @RequestParam int partNo,
            @RequestParam(required = false) String sha256,
            @RequestParam("file") MultipartFile file) {
        return resumableMaterialUploadService.uploadPart(uploadId, partNo, sha256, file);
    }

    @PostMapping("/attachments/upload-sessions/complete")
    public Map<String, Object> completeUpload(@RequestBody Map<String, String> body) {
        return resumableMaterialUploadService.completeAndRegister(body.get("uploadId"));
    }

    @PostMapping("/attachments/upload-sessions/status")
    public Map<String, Object> uploadSessionStatus(@RequestBody Map<String, String> body) {
        return resumableMaterialUploadService.progress(body.get("uploadId"));
    }

    @PostMapping("/attachments/ocr/progress")
    public Map<String, Object> ocrProgress(@RequestBody Map<String, String> body) {
        return attachmentService.ocrProgress(body.get("attachmentId"));
    }

    @PostMapping("/attachments/ocr/cancel")
    public Map<String, Boolean> cancelOcr(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.OcrControlReq req) {
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_CANCEL", req, true,
                Boolean.class, Map.class,
                actionId -> {
                    attachmentService.cancelObjectOcr(req.getAttachmentId());
                    return Boolean.TRUE;
                },
                (doc, ignored) -> {
                    caseAnalysisSupport.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
                    return Map.of("ok", true);
                });
    }

    @PostMapping("/attachments/ocr/resume")
    public Map<String, Boolean> resumeOcr(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.OcrControlReq req) {
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_RESUME", req, true,
                Boolean.class, Map.class,
                actionId -> {
                    attachmentService.resumeObjectOcr(req.getAttachmentId());
                    return Boolean.TRUE;
                },
                (doc, ignored) -> {
                    caseAnalysisSupport.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
                    return Map.of("ok", true);
                });
    }

    @PostMapping("/attachments/recognize/metrics")
    public RecognitionMetrics.Snapshot recognizeMetrics() {
        return recognitionMetrics.snapshot();
    }

    @PostMapping({"/attachments/status", "/attachments/organize/status"})
    public AttachmentUploadRes attachmentStatus(@RequestBody(required = false) Map<String, Object> body) {
        Object raw = body == null ? null : body.get("attachmentId");
        String id = raw == null ? null : String.valueOf(raw).trim();
        if (id == null || id.isBlank() || "null".equals(id)) {
            throw new IllegalArgumentException("附件不能为空");
        }
        return attachmentService.organizeStatus(id);
    }

    @PostMapping("/causes/search")
    public Map<String, Object> searchCauses(@RequestBody(required = false) CauseSearchReq req) {
        Map<String, Object> body = new LinkedHashMap<>();
        CaseCauseCatalog catalog = caseCauseCatalog.getIfAvailable();
        if (catalog == null) {
            body.put("ok", false);
            body.put("message", "案由库未启用");
            body.put("items", List.of());
            return body;
        }
        CauseSearchReq q = req == null ? new CauseSearchReq() : req;
        int limit = q.getLimit() == null ? 15 : q.getLimit();
        List<CaseCauseEntry> hits = catalog.search(
                q.getKeyword(),
                q.getLevelNo(),
                q.getParentCode(),
                q.getLeafOnly(),
                limit,
                q.getFactContext());
        List<Map<String, Object>> items = new ArrayList<>();
        for (CaseCauseEntry e : hits) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.id());
            m.put("code", e.code());
            m.put("name", e.name());
            m.put("fullPath", e.fullPath());
            m.put("levelNo", e.levelNo());
            m.put("leaf", e.leaf());
            items.add(m);
        }
        body.put("ok", true);
        body.put("count", items.size());
        body.put("items", items);
        return body;
    }
}
