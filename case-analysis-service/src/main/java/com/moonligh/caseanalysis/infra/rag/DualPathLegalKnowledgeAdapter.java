package com.moonligh.caseanalysis.infra.rag;

import com.moonligh.caseanalysis.common.knowledge.CaseHit;
import com.moonligh.caseanalysis.common.knowledge.KnowledgeKind;
import com.moonligh.caseanalysis.common.knowledge.KnowledgeQuery;
import com.moonligh.caseanalysis.common.knowledge.KnowledgeSnapshot;
import com.moonligh.caseanalysis.common.knowledge.LegalKnowledgeGateway;
import com.moonligh.caseanalysis.common.knowledge.StatuteHit;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 把现有双路 RAG/MCP 检索适配为 common-knowledge 网关。厂商客户端仍留在 infra。
 */
@Component
public class DualPathLegalKnowledgeAdapter implements LegalKnowledgeGateway {

    private final DualPathLegalRagService rag;

    public DualPathLegalKnowledgeAdapter(DualPathLegalRagService rag) {
        this.rag = rag;
    }

    @Override
    public KnowledgeSnapshot search(KnowledgeQuery query) {
        KnowledgeQuery q = query == null ? new KnowledgeQuery("", List.of(), KnowledgeKind.BOTH) : query;
        List<StatuteHit> statutes = new ArrayList<>();
        List<CaseHit> cases = new ArrayList<>();
        if (q.kind() != KnowledgeKind.CASE) {
            for (DocumentPanelItem item : rag.searchStatutesDual(q.text(), q.issues())) {
                statutes.add(toStatute(item));
            }
        }
        if (q.kind() != KnowledgeKind.STATUTE) {
            for (DocumentPanelItem item : rag.searchCasesDual(q.text(), q.issues())) {
                cases.add(toCase(item));
            }
        }
        return new KnowledgeSnapshot(statutes, cases);
    }

    private static StatuteHit toStatute(DocumentPanelItem item) {
        if (item == null) {
            return new StatuteHit("", "", "", "");
        }
        return new StatuteHit(item.getRetrievalHitId(), item.getName(), item.getArticleNo(), item.getContent());
    }

    private static CaseHit toCase(DocumentPanelItem item) {
        if (item == null) {
            return new CaseHit("", "", "", "", "", "");
        }
        return new CaseHit(
                item.getRetrievalHitId(),
                item.getCaseNo(),
                item.getTitle(),
                item.getCourt(),
                item.getDecisionDate(),
                item.getIssueDate());
    }
}
