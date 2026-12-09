package com.moonligh.caseanalysis.domain.document.enums;

import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * 文书类型。专项范围：1/2/3/5/6/7；code=4 为通用法律文书草稿（非专项）。
 */
@Getter
public enum DocumentTypeEnum {

    /** code=1, desc=民事起诉状 */
    CIVIL_COMPLAINT(1, "民事起诉状"),
    /** code=2, desc=民事答辩状 */
    CIVIL_ANSWER(2, "民事答辩状"),
    /** code=3, desc=律师函 */
    LAWYER_LETTER(3, "律师函"),
    /** code=4, desc=通用法律文书草稿（非专项） */
    GENERAL_DRAFT(4, "通用法律文书草稿"),
    /** code=5, desc=管辖权异议申请书 */
    JURISDICTION_OBJECTION(5, "管辖权异议申请书"),
    /** code=6, desc=延期举证申请书 */
    EXTEND_EVIDENCE(6, "延期举证申请书"),
    /** code=7, desc=强制执行申请书 */
    ENFORCEMENT_APPLICATION(7, "强制执行申请书"),
    ;

    private static final Map<Integer, DocumentTypeEnum> ENUM_MAP = new HashMap<>();

    static {
        for (DocumentTypeEnum item : values()) {
            ENUM_MAP.put(item.getCode(), item);
        }
    }

    /** 编码 */
    private final Integer code;
    /** 描述 */
    private final String desc;

    DocumentTypeEnum(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析枚举。
     *
     * @param code 编码，可为 null
     * @return 枚举；找不到或 code 为 null 时返回 null
     */
    public static DocumentTypeEnum getByCode(Integer code) {
        return code == null ? null : ENUM_MAP.get(code);
    }

    /**
     * 判断编码是否合法。
     *
     * @param code 编码
     * @return 是否存在对应文书类型
     */
    public static boolean isValid(Integer code) {
        return getByCode(code) != null;
    }

    /**
     * 是否属于专项文书范围（6 类）。
     */
    public static boolean isSpecialScope(Integer code) {
        if (code == null) {
            return false;
        }
        return code == 1 || code == 2 || code == 3 || code == 5 || code == 6 || code == 7;
    }
}
