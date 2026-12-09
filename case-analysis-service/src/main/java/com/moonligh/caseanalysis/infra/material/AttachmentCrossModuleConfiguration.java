package com.moonligh.caseanalysis.infra.material;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisEvalCheckpointEnum;
import com.moonligh.caseanalysis.domain.document.req.PolishPromptReq;
import com.moonligh.caseanalysis.domain.document.res.PolishPromptRes;
import com.moonligh.caseanalysis.infra.caeval.CaseAnalysisEvalReporter;
import com.moonligh.caseanalysis.material.AttachmentPolishPort;
import com.moonligh.caseanalysis.material.MaterialConfirmEvalPort;
import com.moonligh.caseanalysis.service.document.PromptPolishService;
import com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService;
import com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationSnapshot;
import com.moonligh.caseanalysis.service.p01p02.P01P02EvalSampleFactory;
import com.moonligh.caseanalysis.service.p01p02.P01P02QualityScorer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * 把 draft 润色、analysis 评测接到 material 端口，避免 material 向上依赖。
 */
@Configuration
public class AttachmentCrossModuleConfiguration {

    @Bean
    AttachmentPolishPort attachmentPolishPort(PromptPolishService promptPolishService) {
        return (fileName, excerpt) -> {
            PolishPromptReq req = new PolishPromptReq();
            String payload = excerpt.startsWith("【附件：")
                    ? excerpt
                    : "【附件：" + fileName + "】\n" + excerpt;
            req.setText(payload);
            PolishPromptRes res = promptPolishService.polish(req);
            String polished = res == null ? null : res.getPolishedText();
            return StringUtils.hasText(polished) ? polished.trim() : null;
        };
    }

    @Bean
    MaterialConfirmEvalPort materialConfirmEvalPort(
            CaseAnalysisEvalReporter evalReporter, MaterialConfirmationService confirmationService) {
        P01P02QualityScorer scorer = new P01P02QualityScorer();
        return new MaterialConfirmEvalPort() {
            @Override
            public void reportComplete(
                    String sessionId,
                    String attachmentId,
                    String fileName,
                    String reviewerId,
                    String organizeVersion) {
                MaterialConfirmationSnapshot snap = confirmationService.snapshot(attachmentId, organizeVersion);
                var sample = P01P02EvalSampleFactory.fromSnapshot(snap);
                var card = scorer.score(sample);
                Map<String, Object> p01p02 = new LinkedHashMap<>();
                p01p02.put("aiQualityScore", card.aiQualityScore());
                p01p02.put("materialCompletenessScore", card.materialCompletenessScore());
                p01p02.put("passed", card.passed());
                p01p02.put("hardDefects", card.hardDefects());
                p01p02.put("fieldF1", sample.fieldF1());
                p01p02.put("locatorAccuracy", sample.locatorAccuracy());
                p01p02.put("stateMachineScore", sample.stateMachineScore());
                p01p02.put("factUpgradeErrors", sample.factUpgradeErrors());
                Map<String, Object> output = new LinkedHashMap<>();
                output.put("status", "COMPLETE");
                output.put("materialVersion", organizeVersion);
                output.put("p01p02", p01p02);
                evalReporter.reportAsync(
                        sessionId,
                        CaseAnalysisEvalCheckpointEnum.MATERIAL_CONFIRM,
                        Map.of(
                                "attachmentId", attachmentId,
                                "fileName", fileName == null ? "" : fileName,
                                "reviewerId", reviewerId == null ? "" : reviewerId),
                        output,
                        "PAGE_FACTS_V1");
            }

            @Override
            public void reportFailed(
                    String sessionId,
                    String attachmentId,
                    String fileName,
                    String reviewerId,
                    String error) {
                evalReporter.reportAsync(
                        sessionId,
                        CaseAnalysisEvalCheckpointEnum.MATERIAL_CONFIRM,
                        Map.of(
                                "attachmentId", attachmentId,
                                "fileName", fileName == null ? "" : fileName,
                                "reviewerId", reviewerId == null ? "" : reviewerId),
                        Map.of("status", "FAILED", "error", error),
                        "PAGE_FACTS_V1");
            }
        };
    }
}
