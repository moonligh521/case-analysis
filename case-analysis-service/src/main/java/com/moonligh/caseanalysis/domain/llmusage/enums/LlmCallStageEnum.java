package com.moonligh.caseanalysis.domain.llmusage.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * LLM 调用环节。数字码按业务分组：
 * 1xx 材料层 / 2xx 案情分析（末两位即节点号）/ 3xx 文书起草 / 4xx 通用 / 5xx 向量。
 */
@Getter
public enum LlmCallStageEnum {
    /** 页级 OCR 识别 */
    OCR_PAGE(101, "页级OCR"),
    /** 版面预检（VL） */
    OCR_LAYOUT(102, "版面预检"),
    /** 材料整理 */
    MATERIAL_ORGANIZE(103, "材料整理"),

    /** P02 同步案情（当前不调 LLM，保留占位以免码位错位） */
    CA_P02(202, "P02同步案情"),
    /** P03 案情梳理（带 Tool） */
    CA_P03(203, "P03案情梳理"),
    /** P04 争议焦点 */
    CA_P04(204, "P04争议焦点"),
    /** P05 争议阐述 */
    CA_P05(205, "P05争议阐述"),
    /** P06 裁判预测 */
    CA_P06(206, "P06裁判预测"),
    /** P07 法律适用（带 Tool） */
    CA_P07(207, "P07法律适用"),
    /** P08 法律意见 */
    CA_P08(208, "P08法律意见"),
    /** P09 证据清单 */
    CA_P09(209, "P09证据清单"),
    /** P10 延展分析 */
    CA_P10(210, "P10延展分析"),
    /** P11 质检 */
    CA_P11(211, "P11质检"),

    /** 文书起草：案情结构化解析 */
    DRAFT_CASE_PARSE(301, "文书-案情解析"),
    /** 文书起草：争议点抽取 */
    DRAFT_ISSUE_EXTRACT(302, "文书-争议点抽取"),
    /** 文书起草：侧栏法条释义 */
    DRAFT_PANEL_STATUTE(303, "文书-侧栏法条释义"),
    /** 文书起草：侧栏案例关联 */
    DRAFT_PANEL_CASE(304, "文书-侧栏案例关联"),
    /** 文书起草：正文起草 */
    DRAFT_BODY(305, "文书-正文起草"),
    /** 文书起草：引用净化 */
    DRAFT_CITATION_CLEAN(306, "文书-引用净化"),
    /** 文书起草：全文改写 */
    DRAFT_REVISE_FULL(307, "文书-全文改写"),
    /** 文书起草：选区改写 */
    DRAFT_REVISE_SELECTION(308, "文书-选区改写"),
    /** 文书起草：案情润色 */
    DRAFT_PROMPT_POLISH(309, "文书-案情润色"),

    /** 法律问答 */
    LEGAL_QA(401, "法律问答"),
    /** 旁路评测 AI 打分 */
    EVAL_SCORE(402, "旁路评测打分"),

    /** 检索 query 向量化 */
    QUERY_EMBEDDING(501, "检索向量化"),

    /** 未归类：埋点漏传或节点码非法时的兜底，便于事后发现遗漏 */
    UNKNOWN(999, "未归类");

    /** 案情分析段码位基数：202..211 对应 P02..P11 */
    private static final int CASE_ANALYSIS_BASE = 200;

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    /** code → 枚举索引 */
    private static final Map<Integer, LlmCallStageEnum> BY_CODE;

    static {
        // 构建不可变索引表
        Map<Integer, LlmCallStageEnum> map = new HashMap<>();
        // 遍历全部枚举常量
        for (LlmCallStageEnum e : values()) {
            // 以 code 为键放入
            map.put(e.code, e);
        }
        // 冻结映射
        BY_CODE = Collections.unmodifiableMap(map);
    }

    // 构造枚举
    LlmCallStageEnum(Integer code, String desc) {
        // 写入数字码
        this.code = code;
        // 写入中文描述
        this.desc = desc;
    }

    // 按数字码解析；未知返回 null
    public static LlmCallStageEnum getByCode(Integer code) {
        // 空码直接返回空
        if (code == null) {
            return null;
        }
        // 从索引表取值
        return BY_CODE.get(code);
    }

    /**
     * 按案情分析节点码解析（"P03" → CA_P03）。
     * 非法或无对应码一律回落 {@link #UNKNOWN}：埋点不得因节点码异常影响业务。
     */
    public static LlmCallStageEnum ofCaseAnalysisNode(String nodeCode) {
        // 节点码固定三字符且以 P 开头
        if (nodeCode == null || nodeCode.length() != 3 || nodeCode.charAt(0) != 'P') {
            return UNKNOWN;
        }
        try {
            // 取末两位作为节点号
            int nodeNo = Integer.parseInt(nodeCode.substring(1));
            // 加基数落到案情分析码段
            LlmCallStageEnum hit = getByCode(CASE_ANALYSIS_BASE + nodeNo);
            // 未登记的节点号（如 P00、P01）回落
            return hit == null ? UNKNOWN : hit;
        } catch (NumberFormatException e) {
            // 末两位非数字
            return UNKNOWN;
        }
    }

    /** 案情分析段：P02–P11，码 202–211。 */
    public boolean isCaseAnalysis() {
        return code != null && code >= 202 && code <= 211;
    }

    /** 文书起草段：301–309。 */
    public boolean isDocumentDraft() {
        return code != null && code >= 301 && code <= 309;
    }

    /** 材料层：OCR / 版面预检 / 整理，码 101–103。 */
    public boolean isMaterial() {
        return code != null && code >= 101 && code <= 103;
    }
}
