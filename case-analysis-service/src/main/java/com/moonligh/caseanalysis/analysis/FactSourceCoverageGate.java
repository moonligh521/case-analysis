package com.moonligh.caseanalysis.analysis;

import com.moonligh.caseanalysis.material.OcrRevision;
import java.util.List;

/** CONFIRMED 事实必须能回溯到 P01 附件与页码。 */
public interface FactSourceCoverageGate {

    record GateResult(boolean passed, String code, String message) {
        public static GateResult pass() {
            return new GateResult(true, "PASSED", null);
        }

        public static GateResult fail(String code, String message) {
            return new GateResult(false, code, message);
        }
    }

    GateResult validate(FactSummaryRevision summary, List<OcrRevision> ocrRevisions);
}
