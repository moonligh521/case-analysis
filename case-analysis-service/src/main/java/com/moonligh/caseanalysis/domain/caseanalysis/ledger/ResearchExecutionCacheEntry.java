package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Frozen raw retrieval result keyed independently from issueRevision. */
@Data
public class ResearchExecutionCacheEntry {
    private String cacheKey;
    private String sessionId;
    private String factRevision;
    private String normalizedQuestion;
    private ResearchQuestion.Type type;
    /** NORMATIVE | CASE. */
    private String leg;
    /** SUCCESS | SKIPPED_BUDGET | SKIPPED_DEADLINE | FAILED. */
    private String status;
    private long cachedAtEpochMs;
    /** VERIFIED | NO_AUTHORITY; normative leg only. */
    private String verificationStatus;
    private List<String> verifiedHitIds = new ArrayList<>();
    private List<DocumentPanelItem> normativeHits = new ArrayList<>();
    private List<DocumentPanelItem> caseHits = new ArrayList<>();
    private boolean normativeBudgetExceeded;
    private boolean normativeFailed;
    private boolean caseBudgetExceeded;
    private boolean caseFailed;
}
