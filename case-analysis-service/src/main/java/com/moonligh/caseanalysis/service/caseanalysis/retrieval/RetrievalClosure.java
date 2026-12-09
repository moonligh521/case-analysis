package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;

/** P05 单争点检索闭环结果：冻结可引用命中并记录 usedBy。 */
public final class RetrievalClosure {

    private final String issueCode;
    private final RetrievalClosureStatus status;
    private final List<DocumentPanelItem> frozenStatutes;
    private final List<DocumentPanelItem> frozenCases;
    private final List<String> unresolvedReasons;
    private final List<String> usedBy;

    public RetrievalClosure(
            String issueCode,
            RetrievalClosureStatus status,
            List<DocumentPanelItem> frozenStatutes,
            List<DocumentPanelItem> frozenCases,
            List<String> unresolvedReasons,
            List<String> usedBy) {
        this.issueCode = issueCode == null ? "" : issueCode;
        this.status = status == null ? RetrievalClosureStatus.FAILED : status;
        this.frozenStatutes = frozenStatutes == null ? List.of() : List.copyOf(frozenStatutes);
        this.frozenCases = frozenCases == null ? List.of() : List.copyOf(frozenCases);
        this.unresolvedReasons = unresolvedReasons == null ? List.of() : List.copyOf(unresolvedReasons);
        this.usedBy = usedBy == null ? new ArrayList<>() : new ArrayList<>(usedBy);
    }

    public String issueCode() {
        return issueCode;
    }

    public RetrievalClosureStatus status() {
        return status;
    }

    public List<DocumentPanelItem> frozenStatutes() {
        return frozenStatutes;
    }

    public List<DocumentPanelItem> frozenCases() {
        return frozenCases;
    }

    public List<String> unresolvedReasons() {
        return unresolvedReasons;
    }

    public List<String> usedBy() {
        return List.copyOf(usedBy);
    }

    public boolean allowsCitation() {
        return status.allowsCitation();
    }

    /** 下游 Tab 消费本闭环时登记 usedBy。 */
    public void markUsedBy(String consumer) {
        if (consumer == null || consumer.isBlank()) {
            return;
        }
        String c = consumer.trim();
        if (!usedBy.contains(c)) {
            usedBy.add(c);
        }
    }

    public boolean containsHitId(String hitId) {
        if (hitId == null || hitId.isBlank() || !allowsCitation()) {
            return false;
        }
        String id = hitId.trim();
        for (DocumentPanelItem s : frozenStatutes) {
            if (s != null && id.equals(s.getRetrievalHitId())) {
                return true;
            }
        }
        for (DocumentPanelItem c : frozenCases) {
            if (c != null && id.equals(c.getRetrievalHitId())) {
                return true;
            }
        }
        return false;
    }
}
