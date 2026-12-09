package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.CaseCauseGate;
import com.moonligh.caseanalysis.service.caseanalysis.agent.P03NarrativeAgent;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class P03CauseResolver {

    private final CaseCauseGate caseCauseGate;
    private final P03NarrativeAgent narrativeAgent;
    private final P03Properties properties;

    public CaseOrganizeSnapshot resolve(
            CaseOrganizeSnapshot snap, String evidence, P03Deadline deadline, String cancellationKey) {
        CaseOrganizeSnapshot normalized = caseCauseGate.normalize(snap, false, evidence, true);
        if (normalized == null) {
            return snap;
        }
        if (!"UNRESOLVED".equalsIgnoreCase(normalized.getCauseMatchStatus())
                && !"UNMATCHED".equalsIgnoreCase(normalized.getCauseMatchStatus())) {
            return normalized;
        }
        Duration causeTimeout = deadline.remaining(Duration.ofSeconds(properties.getCauseCallTimeoutSeconds()));
        if (causeTimeout.toSeconds() < 5) {
            if (!StringUtils.hasText(normalized.getCauseOfAction())) {
                normalized.setCauseOfAction(
                        StringUtils.hasText(snap.getCauseOfAction())
                                ? snap.getCauseOfAction()
                                : "合同纠纷（待律师确认具体案由）");
            }
            return normalized;
        }
        try {
            String payload = buildCausePayload(normalized, evidence);
            String raw = narrativeAgent.runCause(
                    payload,
                    ModelCallOptions.of(causeTimeout, cancellationKey + ":CAUSE"));
            if (StringUtils.hasText(raw) && raw.contains("causeOfAction")) {
                normalized.setCauseOfAction(extractCause(raw));
            }
        } catch (Exception ignored) {
            if (!StringUtils.hasText(normalized.getCauseOfAction())) {
                normalized.setCauseOfAction("合同纠纷（待律师确认具体案由）");
            }
        }
        return normalized;
    }

    private static String buildCausePayload(CaseOrganizeSnapshot snap, String evidence) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("causeOfActionCandidate", snap.getCauseOfAction());
        body.put("facts", snap.getFacts() == null ? List.of() : snap.getFacts().stream().limit(5).toList());
        body.put("evidenceHint", evidence == null ? "" : evidence.substring(0, Math.min(500, evidence.length())));
        return "【P03_CAUSE】" + body;
    }

    private static String extractCause(String raw) {
        int idx = raw.indexOf("causeOfAction");
        if (idx < 0) {
            return raw.trim();
        }
        int colon = raw.indexOf(':', idx);
        if (colon < 0) {
            return raw.trim();
        }
        String rest = raw.substring(colon + 1).replace("\"", "").trim();
        int comma = rest.indexOf(',');
        return comma > 0 ? rest.substring(0, comma).trim() : rest.trim();
    }
}
