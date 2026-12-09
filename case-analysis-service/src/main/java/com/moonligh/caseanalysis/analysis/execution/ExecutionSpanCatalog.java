package com.moonligh.caseanalysis.analysis.execution;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 冻结的内部观测 Span 目录。名称不是业务步骤，禁止进入 next-step / 状态机 / 前端步骤枚举。
 */
public final class ExecutionSpanCatalog {

    public static final String ACTION_CLAIM = "ACTION_CLAIM";
    public static final String CONTEXT_COMPILE = "CONTEXT_COMPILE";
    public static final String PROMPT_MANIFEST_RESOLVE = "PROMPT_MANIFEST_RESOLVE";
    public static final String EXECUTE = "EXECUTE";
    public static final String OUTPUT_PARSE_VALIDATE = "OUTPUT_PARSE_VALIDATE";
    public static final String PERSIST = "PERSIST";
    public static final String EVAL_DISPATCH = "EVAL_DISPATCH";

    public static final String OCR_PAGE = "OCR_PAGE";
    public static final String PAGE_QUALITY = "PAGE_QUALITY";
    public static final String ANCHOR_BUILD = "ANCHOR_BUILD";
    public static final String MATERIAL_FACT_EXTRACT = "MATERIAL_FACT_EXTRACT";
    public static final String CONFLICT_CLUSTER = "CONFLICT_CLUSTER";
    public static final String CONFIRM_FREEZE = "CONFIRM_FREEZE";
    public static final String FACT_NORMALIZE = "FACT_NORMALIZE";
    public static final String PROPOSITION_COMPILE = "PROPOSITION_COMPILE";
    public static final String ELEMENT_COMPILE = "ELEMENT_COMPILE";
    public static final String ISSUE_ACTIVATE = "ISSUE_ACTIVATE";
    public static final String RQ_BUILD = "RQ_BUILD";
    public static final String BILATERAL_REASON = "BILATERAL_REASON";
    public static final String CONCLUSION_VALIDATE = "CONCLUSION_VALIDATE";
    public static final String PROJECTION_INPUT_CHECK = "PROJECTION_INPUT_CHECK";
    public static final String RESULT_COMPOSE = "RESULT_COMPOSE";
    public static final String RESULT_VALIDATE = "RESULT_VALIDATE";
    public static final String QUERY_PLAN = "QUERY_PLAN";
    public static final String NORMATIVE_SEARCH = "NORMATIVE_SEARCH";
    public static final String CASE_SEARCH = "CASE_SEARCH";
    public static final String HIT_RANK = "HIT_RANK";
    public static final String AUTHORITY_VERIFY = "AUTHORITY_VERIFY";
    public static final String READ_UPSTREAM_REPORTS = "READ_UPSTREAM_REPORTS";
    public static final String DETERMINISTIC_AUDIT = "DETERMINISTIC_AUDIT";
    public static final String FINALIZE_PUBLISH = "FINALIZE_PUBLISH";

    public static final List<String> COMMON = List.of(
            ACTION_CLAIM, CONTEXT_COMPILE, PROMPT_MANIFEST_RESOLVE, EXECUTE,
            OUTPUT_PARSE_VALIDATE, PERSIST, EVAL_DISPATCH);

    public static final Map<String, List<String>> NODE_SPANS = Map.ofEntries(
            Map.entry("P01", List.of(OCR_PAGE, PAGE_QUALITY, ANCHOR_BUILD)),
            Map.entry("P02", List.of(MATERIAL_FACT_EXTRACT, CONFLICT_CLUSTER, CONFIRM_FREEZE)),
            Map.entry("P03", List.of(FACT_NORMALIZE, PROPOSITION_COMPILE, ELEMENT_COMPILE)),
            Map.entry("P04", List.of(ISSUE_ACTIVATE, RQ_BUILD)),
            Map.entry("P05", List.of(BILATERAL_REASON, CONCLUSION_VALIDATE)),
            Map.entry("P06", List.of(PROJECTION_INPUT_CHECK, RESULT_COMPOSE, RESULT_VALIDATE)),
            Map.entry("P07", List.of(QUERY_PLAN, NORMATIVE_SEARCH, CASE_SEARCH, HIT_RANK, AUTHORITY_VERIFY)),
            Map.entry("P08", List.of(PROJECTION_INPUT_CHECK, RESULT_COMPOSE, RESULT_VALIDATE)),
            Map.entry("P09", List.of(PROJECTION_INPUT_CHECK, RESULT_COMPOSE, RESULT_VALIDATE)),
            Map.entry("P10", List.of(PROJECTION_INPUT_CHECK, RESULT_COMPOSE, RESULT_VALIDATE)),
            Map.entry("P11", List.of(READ_UPSTREAM_REPORTS, DETERMINISTIC_AUDIT, FINALIZE_PUBLISH)));

    public static final Set<String> ALL_STAGE_CODES;

    static {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(COMMON);
        NODE_SPANS.values().forEach(all::addAll);
        ALL_STAGE_CODES = Set.copyOf(all);
    }

    private ExecutionSpanCatalog() {}

    public static boolean isKnown(String stageCode) {
        return stageCode != null && ALL_STAGE_CODES.contains(stageCode);
    }

    public static void requireKnown(String stageCode) {
        if (!isKnown(stageCode)) {
            throw new IllegalArgumentException("未知观测 Span，禁止当作业务步骤: " + stageCode);
        }
    }
}
