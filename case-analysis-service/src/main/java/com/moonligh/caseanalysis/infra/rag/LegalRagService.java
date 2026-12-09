package com.moonligh.caseanalysis.infra.rag;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.time.LocalDate;

/**
 * 法律文书起草只读 RAG：法规 / 案例分库检索。
 */
public interface LegalRagService {

    /**
     * 检索法规条目（type=2）；explanation 留空由二次 LLM 填充。
     */
    List<DocumentPanelItem> searchStatutes(String caseText);

    /** 历史行为案件的无时效过滤补检；默认实现保持兼容自建知识库。 */
    default List<DocumentPanelItem> searchStatutesIncludingHistoricalCandidates(String caseText, LocalDate behaviorDate) {
        return searchStatutes(caseText);
    }

    /**
     * 检索参考案例（type=3）；relevance 留空；未配置案例库返回空列表。
     */
    List<DocumentPanelItem> searchCases(String caseText);
}
