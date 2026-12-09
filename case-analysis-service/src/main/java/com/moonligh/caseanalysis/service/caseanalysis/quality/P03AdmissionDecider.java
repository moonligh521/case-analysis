package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.EvidenceAvailability;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.FactClosureState;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AdmissionBlocker;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactClosure;
import com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 只按事实闭环与主体状态决定是否进入下游；不以 qualityScore&lt;85 作为事实准入。
 */
@Component
public class P03AdmissionDecider {

    public P03AdmissionDecision decide(
            CaseOrganizeSnapshot snap, CaseAnalysisSessionDocument doc, List<FactClosure> closures) {
        List<AdmissionBlocker> blockers = new ArrayList<>();

        if (hasPendingParty(doc, snap)) {
            blockers.add(AdmissionBlocker.builder()
                    .code("PARTY_PENDING")
                    .factKey("PARTY")
                    .availability(EvidenceAvailability.MANUAL_CONFIRM_REQUIRED)
                    .recommendedAction("COMPLETE_PARTY_VERIFY")
                    .message("主体同一性待核，不得启动实体法律结论生成")
                    .build());
        }

        List<FactClosure> required = closures == null ? List.of() : closures;
        for (FactClosure c : required) {
            if (c == null || !c.isRequiredForAdmission()) {
                continue;
            }
            FactClosureState min = parseMin(c.getMinAcceptableState());
            if (FactClosureProjector.meets(c.getState(), min)) {
                continue;
            }
            String code = mapCode(c.getAvailability());
            blockers.add(AdmissionBlocker.builder()
                    .code(code)
                    .factKey(c.getFactKey())
                    .availability(c.getAvailability())
                    .recommendedAction(recommend(c.getAvailability()))
                    .sourceIds(c.getMaterialArtifactIds() == null ? List.of() : c.getMaterialArtifactIds())
                    .message(StringUtils.hasText(c.getBlockingReason())
                            ? c.getBlockingReason()
                            : c.getFactKey() + " 未达准入最低状态 " + min)
                    .build());
        }

        blockers.sort(Comparator.comparingInt(P03AdmissionDecider::priority));
        AdmissionBlocker primary = blockers.isEmpty() ? null : blockers.get(0);

        if (primary != null) {
            return decision(
                    AdmissionStatus.READY_WITH_RISK,
                    "READY_WITH_RISK",
                    primary.getMessage() + "；可继续分析，相关结论将降置信度。",
                    true,
                    true,
                    "FULL_DELIVERY",
                    "NONE",
                    primary,
                    blockers,
                    required);
        }
        return decision(
                AdmissionStatus.READY,
                "READY",
                "案情就绪，可进入全链路交付",
                true,
                false,
                "FULL_DELIVERY",
                "NONE",
                null,
                blockers,
                required);
    }

    private static P03AdmissionDecision decision(
            AdmissionStatus status,
            String readinessCode,
            String message,
            boolean full,
            boolean diagnostic,
            String mode,
            String retryScope,
            AdmissionBlocker primary,
            List<AdmissionBlocker> blockers,
            List<FactClosure> required) {
        return P03AdmissionDecision.builder()
                .status(status)
                .readinessCode(readinessCode)
                .message(message)
                .canRunFullPipeline(full)
                .canRunDiagnosticPipeline(diagnostic)
                .pipelineMode(mode)
                .retryScope(retryScope)
                .primaryBlocker(primary)
                .blockers(blockers)
                .requiredFacts(required)
                .build();
    }

    private static boolean hasPendingParty(CaseAnalysisSessionDocument doc, CaseOrganizeSnapshot snap) {
        if (doc != null && doc.getPartyIdentityTasks() != null) {
            for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
                if (t != null && t.getStatus() == PartyVerificationStatus.PENDING_MANUAL) {
                    return true;
                }
            }
        }
        if (doc != null && doc.getPartyResolutions() != null) {
            boolean pending = doc.getPartyResolutions().stream()
                    .anyMatch(p -> p != null && "PENDING_VERIFY".equalsIgnoreCase(p.getStatus()));
            if (pending) {
                return true;
            }
        }
        if (snap != null && snap.getPendingCheckItems() != null) {
            return snap.getPendingCheckItems().stream()
                    .anyMatch(p -> p != null
                            && ("PARTY_IDENTITY".equalsIgnoreCase(p.getSemanticTopic())
                                    || (p.getMessage() != null && p.getMessage().contains("主体同一性"))));
        }
        return false;
    }

    private static FactClosureState parseMin(String raw) {
        if (!StringUtils.hasText(raw)) {
            return FactClosureState.PROVEN;
        }
        try {
            return FactClosureState.valueOf(raw.trim());
        } catch (Exception e) {
            return FactClosureState.PROVEN;
        }
    }

    private static String mapCode(EvidenceAvailability a) {
        if (a == null) {
            return "FACT_MISSING";
        }
        return switch (a) {
            case PRESENT_BUT_NOT_EXTRACTED -> "FACT_NOT_EXTRACTED";
            case OCR_UNREADABLE -> "OCR_UNREADABLE";
            case CONFLICTING -> "CONFLICTING";
            case MANUAL_CONFIRM_REQUIRED -> "PARTY_PENDING";
            case MATERIAL_NOT_PROVIDED, PRESENT_AND_EXTRACTED -> "FACT_MISSING";
        };
    }

    private static String recommend(EvidenceAvailability a) {
        if (a == EvidenceAvailability.PRESENT_BUT_NOT_EXTRACTED) {
            return "REEXTRACT_OR_ANNOTATE";
        }
        if (a == EvidenceAvailability.OCR_UNREADABLE) {
            return "RE_OCR_PAGES";
        }
        if (a == EvidenceAvailability.CONFLICTING) {
            return "MANUAL_CONFIRM";
        }
        return "UPLOAD_SUPPLEMENT";
    }

    private static int priority(AdmissionBlocker b) {
        if (b == null || b.getCode() == null) {
            return 99;
        }
        return switch (b.getCode()) {
            case "PARTY_PENDING" -> 0;
            case "CONFLICTING" -> 1;
            case "FACT_NOT_EXTRACTED", "OCR_UNREADABLE" -> 2;
            case "FACT_MISSING" -> 3;
            case "FAILED_SCORE" -> 4;
            default -> 50;
        };
    }
}
