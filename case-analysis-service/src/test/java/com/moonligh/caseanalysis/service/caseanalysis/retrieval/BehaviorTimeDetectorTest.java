package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BehaviorTimeDetectorTest {

    @Test
    void findsEarliestPastYearFromConfirmedCaseFacts() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("双方于2021年签订合同，2023年发生付款争议");
        doc.setSync(sync);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setFacts(List.of("2022年完成交付"));
        doc.setOrganize(organize);

        assertEquals(2021, BehaviorTimeDetector.earliestPastYear(doc).orElseThrow());
    }

    @Test
    void ignoresNoisyOrFutureYears() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("合同编号20261234，暂无明确履行日期");
        doc.setSync(sync);

        assertFalse(BehaviorTimeDetector.earliestPastYear(doc).isPresent());
    }

    @Test
    void keepsExactBehaviorDateWhenPresent() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("合同于2021年6月15日签订，后续履行发生争议");
        doc.setSync(sync);

        assertEquals(LocalDate.of(2021, 6, 15),
                BehaviorTimeDetector.earliestPastBehaviorDate(doc).orElseThrow());
    }
}
