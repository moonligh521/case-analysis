package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawCaseSearchService;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 裁判预测专用的同院样本检索；只在确有法院信息时调用；有法官则优先同法官子集。 */
@Component
@RequiredArgsConstructor
public class JudgmentSampleRetrievalService {

    private final PkuLawProperties properties;
    private final PkuLawCaseSearchService caseSearchService;
    private final CaseQueryComposer queryComposer;

    public List<DocumentPanelItem> retrieve(CaseAnalysisSessionDocument doc) {
        if (!properties.isJudgmentSampleRetrievalEnabled() || doc == null || doc.getSync() == null
                || !StringUtils.hasText(doc.getSync().getCourt())) {
            return List.of();
        }
        String query = queryComposer.judgmentSampleQuery(doc);
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        List<DocumentPanelItem> sameCourt = caseSearchService.searchJudgmentSamples(
                query, doc.getSync().getCourt());
        if (!StringUtils.hasText(doc.getSync().getJudge())) {
            return sameCourt;
        }
        return SameCourtCaseRetrievalService.preferSameJudge(
                sameCourt,
                doc.getSync().getJudge(),
                properties.getJudgmentSameJudgeMin(),
                properties.getJudgmentSampleTopK());
    }
}
