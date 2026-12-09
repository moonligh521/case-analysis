package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.infra.docparse.OcrReviewService;
import com.moonligh.caseanalysis.infra.docparse.OcrReviewStatus;
import com.moonligh.caseanalysis.infra.docparse.OcrReviewTask;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResultV2;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResultV2Adapter;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevision;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevisionService;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.service.attachment.AttachmentRecord;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisRevisionLayer;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisWriteActionCoordinator;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController @RequestMapping("/legal-ai/cases/ocr-review") @RequiredArgsConstructor
public class OcrReviewController {
    private final OcrReviewService reviewService;
    private final AttachmentService attachmentService;
    private final OcrProperties ocrProperties;
    private final MaterialUserRevisionService revisionService;
    private final CaseAnalysisWriteActionCoordinator writeCoordinator;
    private final CaseAnalysisSupport caseAnalysisSupport;

    @PostMapping("/list")
    public List<OcrReviewTask> list(@RequestBody Map<String,Object> body){
        String id=required(body,"attachmentId");
        attachmentService.find(id).orElseThrow(()->new IllegalArgumentException("附件不存在："+id));
        return reviewService.list(id);
    }
    @PostMapping("/recognition-v2")
    public RecognitionResultV2 recognitionV2(@RequestBody Map<String,Object> body){
        String id=required(body,"attachmentId");AttachmentRecord record=attachmentService.find(id)
                .orElseThrow(()->new IllegalArgumentException("附件不存在："+id));
        return RecognitionResultV2Adapter.fromLegacy(id,record.getRecognition(),ocrProperties);
    }
    @PostMapping("/decide")
    public Map<String,Boolean> decide(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.OcrReviewDecisionReq req){
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_REVIEW_DECIDE", req, true,
                Boolean.class, Map.class,
                actionId -> {
                    reviewService.decide(req.getTaskId(), OcrReviewStatus.valueOf(req.getStatus()),
                            req.getConfirmedValue(), req.getReviewerId());
                    return Boolean.TRUE;
                },
                (doc, ignored) -> {
                    caseAnalysisSupport.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
                    return Map.of("ok", true);
                });
    }
    @PostMapping("/revision/save")
    public MaterialUserRevision saveRevision(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.OcrRevisionSaveReq req){
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_REVISION_SAVE", req, true,
                MaterialUserRevision.class, MaterialUserRevision.class,
                actionId -> revisionService.save(
                            req.getAttachmentId(), req.getConfirmedText(), req.getReviewerId(),
                            ocrProperties.getRecognizePipelineVersion(), actionId),
                (doc, revision) -> {
                    caseAnalysisSupport.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
                    return revision;
                });
    }
    @PostMapping("/revision/confirm")
    public com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes confirmRevision(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.OcrRevisionConfirmReq req){
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "MATERIAL_CONFIRM", req, true,
                com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes.class,
                com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes.class,
                actionId -> {
                    boolean excluded = "EXCLUDED".equalsIgnoreCase(req.getFileRelevance());
                    if (!excluded && (req.getConfirmedText() == null || req.getConfirmedText().isBlank())) {
                        throw new IllegalArgumentException("confirmedText不能为空");
                    }
                    return excluded
                            ? attachmentService.confirmForAnalysis(
                                    req.getSessionId(), req.getAttachmentId(),
                                    req.getConfirmedText() == null ? "" : req.getConfirmedText(),
                                    req.getReviewerId(), "EXCLUDED", req.getMaterialVersion())
                            : attachmentService.confirmForAnalysis(
                                    req.getSessionId(), req.getAttachmentId(),
                                    req.getConfirmedText(), req.getReviewerId(), actionId);
                },
                (doc, res) -> {
                    // 会话保留全部材料历史；下游 gate 依据 MaterialSelection 排除 EXCLUDED。
                    List<String> ids = doc.getAttachmentIds() == null
                            ? new ArrayList<>() : new ArrayList<>(doc.getAttachmentIds());
                    if (!ids.contains(req.getAttachmentId())) {
                        ids.add(req.getAttachmentId());
                        doc.setAttachmentIds(ids);
                    }
                    caseAnalysisSupport.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
                    return res;
                });
    }
    @PostMapping("/revision/list")
    public List<MaterialUserRevision> listRevisions(@RequestBody Map<String,Object> body){
        return revisionService.list(required(body,"attachmentId"));
    }
    @PostMapping("/p01-report")
    public com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes p01Report(@RequestBody Map<String,Object> body){
        return attachmentService.p01Report(required(body,"attachmentId"));
    }
    private static String required(Map<String,Object>b,String k){String v=string(b,k);if(v==null||v.isBlank())throw new IllegalArgumentException(k+"不能为空");return v;}
    private static String string(Map<String,Object>b,String k){Object v=b==null?null:b.get(k);return v==null?null:String.valueOf(v).trim();}
}
