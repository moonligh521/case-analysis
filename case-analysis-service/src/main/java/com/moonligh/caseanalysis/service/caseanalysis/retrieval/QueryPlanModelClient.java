package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

/** 受限检索意图模型；禁止输出结论或可引用条文。 */
public interface QueryPlanModelClient {
    String complete(String systemPrompt, String userPayload);
}
