package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementMode;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties;

public final class CaseAnalysisPrerequisitePolicy {

    private CaseAnalysisPrerequisitePolicy() {
    }

    public static boolean p03Ready(CaseAnalysisSessionDocument doc) {
        return p03Ready(doc, new QualityEnforcementProperties());
    }

    public static boolean p03Ready(
            CaseAnalysisSessionDocument doc, QualityEnforcementProperties enforcement) {
        if (doc == null || doc.getOrganize() == null) {
            return false;
        }
        Boolean latestP03 = latestServerNodeReady(doc, "P03", enforcement);
        if (latestP03 != null) {
            return latestP03;
        }
        if (doc.getAdmissionDecision() != null) {
            return doc.getAdmissionDecision().isCanRunFullPipeline();
        }
        return false;
    }

    public static boolean p05Ready(CaseAnalysisSessionDocument doc) {
        return p05Ready(doc, new QualityEnforcementProperties());
    }

    public static boolean p05Ready(
            CaseAnalysisSessionDocument doc, QualityEnforcementProperties enforcement) {
        return doc != null
                && doc.getDisputes() != null
                && !doc.getDisputes().isEmpty()
                && Boolean.TRUE.equals(latestServerNodeReady(doc, "P05", enforcement));
    }

    private static Boolean latestServerNodeReady(
            CaseAnalysisSessionDocument doc,
            String promptNode,
            QualityEnforcementProperties enforcement) {
        NodeRunRecord latest = null;
        if (doc.getNodeRuns() != null) {
            for (NodeRunRecord run : doc.getNodeRuns()) {
                if (run != null && promptNode.equals(run.getPromptNode())) {
                    latest = run;
                }
            }
        }
        if (latest == null) {
            return null;
        }
        if (!"SUCCEEDED".equalsIgnoreCase(latest.getStatus())) {
            return false;
        }
        if (latest.getQualityStatus() == null) {
            return enforcement == null || enforcement.mode() != QualityEnforcementMode.BLOCK;
        }
        return "PASSED".equalsIgnoreCase(latest.getQualityStatus());
    }
}
