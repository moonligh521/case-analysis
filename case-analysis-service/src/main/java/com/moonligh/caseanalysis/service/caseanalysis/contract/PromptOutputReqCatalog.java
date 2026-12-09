package com.moonligh.caseanalysis.service.caseanalysis.contract;

import java.util.Map;

/**
 * 各节点 outputReq 的合法 JSON 示例。字段集必须与 {@link CaseAnalysisNodeContracts} 一致。
 * 派生字段（P10 questions、P11 issues/status）仍出现在 schema 中，由后端填写，示例用空值占位。
 */
public final class PromptOutputReqCatalog {

    private PromptOutputReqCatalog() {
    }

    public static final String PRIORITY_RULE =
            "【输出契约优先级】运行时 outputSchema 是唯一字段契约。只输出 schema 声明的字段；"
                    + "不得因为本提示词示例、历史兼容字段或自然语言要求新增字段。字段缺失时按 schema "
                    + "规定输出空数组、null、emptyHint 或不足说明，禁止自造替代结构。";

    public static final String BOUNDARY_RULE =
            "【事实检索结论边界】事实只来自用户确认事实、材料事实和明确状态；不确定内容必须保留状态。"
                    + "检索计划、工具调用、精确取条、时效和相关性由系统完成。结论只解释系统提供的已验证法规/案例及事实边界。";

    public static String outputReqJson(String nodeCode) {
        if (nodeCode == null) {
            return "";
        }
        return switch (nodeCode.trim().toUpperCase()) {
            case "P04" -> P04;
            case "P05" -> P05;
            case "P05_BATCH_CONTRACT_DISPUTES" -> P05_BATCH;
            case "P06" -> P06;
            case "P07" -> P07;
            case "P08" -> P08;
            case "P09" -> P09;
            case "P10" -> P10;
            case "P11" -> P11;
            default -> "";
        };
    }

    public static Map<String, String> allCaseAnalysis() {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        m.put("P04", P04);
        m.put("P05", P05);
        m.put("P05_BATCH_CONTRACT_DISPUTES", P05_BATCH);
        m.put("P06", P06);
        m.put("P07", P07);
        m.put("P08", P08);
        m.put("P09", P09);
        m.put("P10", P10);
        m.put("P11", P11);
        return m;
    }

    public static final String P04 = """
            {"disputes":[{"id":"","title":"","disputeType":"FACT","factBasis":"","retrievalQuery":"","elaboration":""}]}""";

    public static final String P05 = """
            {"disputes":[{"id":"","title":"","disputeType":"FACT","elaboration":"","retrievalQuery":""}]}""";

    public static final String P05_BATCH = """
            {"disputes":[{"issueId":"","title":"","claimantView":"","respondentView":"","establishedFacts":[],"unprovenElements":[],"authorityRefs":[],"cautiousPreliminaryView":"","evidenceActions":[],"elaboration":""}]}""";

    public static final String P06 = """
            {"note":"","sampleCount":0,"sampleScope":"","filterCriteria":"","dataGaps":"","supportingFactors":[],"unfavorableFactors":[],"sourceIds":[],"similarCases":[{"title":"","caseNo":"","retrievalHitId":"","court":"","date":"","result":"","sourceIds":[]}]}""";

    public static final String P07 = """
            {"statutes":[{"name":"","articleNo":"","articleTextLocator":"","retrievalHitId":"","content":"","effectiveness":"","behaviorTimeNote":"","currentNote":"","sourceIds":[]}],"cases":[{"title":"","caseNo":"","retrievalHitId":"","court":"","date":"","sourceIds":[]}],"emptyHint":"","sourceIds":[]}""";

    public static final String P08 = """
            {"title":"","sections":[{"h":"","body":"","sourceIds":[]}],"sourceIds":[]}""";

    public static final String P09 = """
            {"existing":[{"name":"","purpose":"","sourceIds":[]}],"toCollect":[{"name":"","purpose":"","sourceIds":[]}],"sourceIds":[]}""";

    public static final String P10 = """
            {"items":[{"question":"","answer":"","sourceIds":[]}],"questions":[],"sourceIds":[]}""";

    public static final String P11 = """
            {"passed":false,"issues":[],"issueItems":[{"code":"ARTICLE_UNRESOLVED","severity":"BLOCK","fieldPath":"","message":"","module":"P07","reRunHint":"重跑法律适用"}],"status":"","purifiedResults":null}""";
}
