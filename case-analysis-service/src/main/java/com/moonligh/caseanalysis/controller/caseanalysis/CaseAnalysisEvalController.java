package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.req.EvalHumanReviewReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.EvalRunReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SessionIdReq;
import com.moonligh.caseanalysis.infra.caeval.CaseAnalysisEvalQueryService;
import com.moonligh.caseanalysis.infra.docparse.OcrEvaluationMetrics;
import com.moonligh.caseanalysis.infra.docparse.OcrEvaluator;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisRevisionLayer;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisWriteActionCoordinator;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 案情分析旁路评测详情（律师打分页：输入/输出/得分/规则）。
 */
@RestController
@RequestMapping("/legal-ai/cases/eval")
@RequiredArgsConstructor
public class CaseAnalysisEvalController {

    private final CaseAnalysisEvalQueryService evalQueryService;
    private final CaseAnalysisWriteActionCoordinator writeCoordinator;

    /** 按会话列出 4 点评测摘要 */
    @PostMapping("/list")
    public Map<String, Object> list(@Valid @RequestBody SessionIdReq req) {
        return evalQueryService.listBySession(req.getSessionId());
    }

    /** 单次评测详情：input/output/items/规则/可信度 */
    @PostMapping("/detail")
    public Map<String, Object> detail(@Valid @RequestBody EvalRunReq req) throws Exception {
        return evalQueryService.detail(req.getSessionId(), req.getRunId());
    }

    /** 律师人工复核落库 */
    @PostMapping("/human-review")
    public Map<String, Object> humanReview(@Valid @RequestBody EvalHumanReviewReq req) throws Exception {
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.ISSUE, "EVAL_HUMAN_REVIEW", req, false,
                Map.class, Map.class,
                actionId -> {
                    try {
                        return evalQueryService.saveHumanReview(
                                req.getSessionId(), req.getRunId(), req.getScores(), req.getTotal(),
                                req.getComment(), req.getScorer());
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                },
                (doc, result) -> result);
    }

    /** 标注真值与 OCR 结果的离线准确率计算。 */
    @PostMapping("/ocr")
    public OcrEvaluationMetrics ocr(@RequestBody Map<String,Object> body) {
        String truth=body==null?null:String.valueOf(body.getOrDefault("groundTruth",""));
        String actual=body==null?null:String.valueOf(body.getOrDefault("recognizedText",""));
        return OcrEvaluator.evaluate(truth,actual);
    }

    private static Long toLong(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (Exception e) {
            return null;
        }
    }
}
