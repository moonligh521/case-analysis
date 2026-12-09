package com.moonligh.caseanalysis.domain.caseanalysis.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * 案情分析旁路评测点（数字码）。
 * <p>前三步以律师确认稿为准；成果区先按 Tab 度量，再对已发布整包终评。
 */
@Getter
public enum CaseAnalysisEvalCheckpointEnum {
    /** ① 同步案情结束 */
    SYNC(1, "同步案情"),
    /** ② 案情梳理结束 */
    ORGANIZE(2, "案情梳理"),
    /** ③ 争议焦点结束 */
    DISPUTE(3, "争议焦点"),
    /** ④ 五结果 + 质检终评 */
    RESULTS(4, "成果终评"),
    /** 附件 OCR 经律师确认后生成的上下文整理稿。 */
    MATERIAL_CONFIRM(5, "附件确认与上下文整理"),
    /** P06 裁判预测已通过 P11 并发布。 */
    RESULT_JUDGMENT(6, "裁判预测"),
    /** P07 法律适用已通过 P11 并发布。 */
    RESULT_LAW(7, "法律适用"),
    /** P08 法律意见已通过 P11 并发布。 */
    RESULT_OPINION(8, "法律意见"),
    /** P09 证据清单已通过 P11 并发布。 */
    RESULT_EVIDENCE(9, "证据清单"),
    /** P10 延展分析已通过 P11 并发布。 */
    RESULT_EXTEND(10, "延展分析");

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    private static final Map<Integer, CaseAnalysisEvalCheckpointEnum> BY_CODE;

    static {
        Map<Integer, CaseAnalysisEvalCheckpointEnum> map = new HashMap<>();
        for (CaseAnalysisEvalCheckpointEnum e : values()) {
            map.put(e.code, e);
        }
        BY_CODE = Collections.unmodifiableMap(map);
    }

    CaseAnalysisEvalCheckpointEnum(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /** 按数字码解析；未知返回 null */
    public static CaseAnalysisEvalCheckpointEnum getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        return BY_CODE.get(code);
    }
}
