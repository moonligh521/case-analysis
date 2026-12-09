package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.agent.QualityGuardAgent;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 异步 P11 文风/论证审阅：不阻塞页面，且不得触发 auto-repair。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class P11AdvisoryReview {

    private final P11SafetyProperties properties;
    private final QualityGuardAgent qualityGuardAgent;

    @Async
    public void reviewAsync(String sessionId, String payloadJson, String causeCode, String causeName) {
        if (!properties.isAdvisoryReviewEnabled() || !StringUtils.hasText(sessionId)) {
            return;
        }
        try {
            String raw = qualityGuardAgent.run(payloadJson, causeCode, causeName);
            log.info("P11 advisory review finished sessionId={} chars={}",
                    sessionId, raw == null ? 0 : raw.length());
        } catch (Exception e) {
            log.warn("P11 advisory review failed sessionId={}: {}", sessionId, e.getMessage());
        }
    }

    /** 将会话侧提示写入 meta（由调用方在落库前合并；异步路径仅记日志时可不落库）。 */
    public static Map<String, Object> hintMeta(String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("p11Advisory", note);
        return m;
    }

    public void attachHint(CaseAnalysisSessionDocument doc, String note) {
        if (doc == null || !StringUtils.hasText(note)) {
            return;
        }
        // 轻量：挂在 session meta 由 orchestrator 已有结构承载；无 meta 字段则仅日志。
        log.info("P11 advisory hint sessionId={}: {}", doc.getSessionId(), note);
    }
}
