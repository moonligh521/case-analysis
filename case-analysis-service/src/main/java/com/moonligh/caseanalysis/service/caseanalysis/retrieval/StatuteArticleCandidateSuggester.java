package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import java.util.List;

/** 无条号时由受限模型给出待验证法规名/条号候选；必须再经 MCP 精确取条。 */
public interface StatuteArticleCandidateSuggester {
    List<Candidate> suggest(String lawName, String issueQuery, String issueTitle);

    record Candidate(String lawName, String articleNo) {}
}
