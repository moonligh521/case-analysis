package com.moonligh.caseanalysis.service.caseanalysis.goldset;

public record GoldCaseEvaluation(
        int p01Matched, int p01Expected,
        int p02Matched, int p02Expected,
        int factsMatched, int factsExpected,
        int propositionsMatched, int propositionsExpected,
        int elementsMatched, int elementsExpected,
        int partyPollutionCount,
        int requiredIssuesMatched, int requiredIssuesExpected,
        int forbiddenIssuesActivated, int forbiddenIssuesExpected,
        int researchQuestionsMatched, int researchQuestionsExpected,
        int authoritiesMatched, int authoritiesExpected,
        int conclusionsMatched, int conclusionsExpected,
        int unsupportedCertainConclusionCount,
        int evidenceGapsMatched, int evidenceGapsExpected,
        int blockersMatched, int blockersExpected,
        int unexpectedBlockerCount) {}
