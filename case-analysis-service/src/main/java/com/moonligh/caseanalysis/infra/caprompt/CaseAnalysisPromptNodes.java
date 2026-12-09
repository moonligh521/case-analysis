package com.moonligh.caseanalysis.infra.caprompt;

/**
 * 案情分析提示词环节编码（正文在运营后台，不在本类）。
 */
public final class CaseAnalysisPromptNodes {

    public static final String WF_MATERIAL = "WF_MATERIAL";

    public static final String OCR_DEFAULT = "OCR_DEFAULT";
    public static final String OCR_TABLE = "OCR_TABLE";
    public static final String OCR_CHAT = "OCR_CHAT";
    public static final String OCR_FORM = "OCR_FORM";
    public static final String OCR_PHOTO = "OCR_PHOTO";
    /** 混排整页 OCR / 分区回退 */
    public static final String OCR_MIXED = "OCR_MIXED";
    public static final String LAYOUT_VL = "LAYOUT_VL";
    public static final String MAT_ORGANIZE = "MAT_ORGANIZE";
    public static final String MAT_MERGE = "MAT_MERGE";
    /** 律师确认稿的结构化证据要素提取（P01.5）通用底座。 */
    public static final String MAT_KEY_FACTS = "MAT_KEY_FACTS";
    /** 合同类专用提取（缺稿时回退 MAT_KEY_FACTS）。 */
    public static final String MAT_KEY_FACTS_CONTRACT = "MAT_KEY_FACTS_CONTRACT";
    /** 仅修复不合法 JSON，不重新分析事实。 */
    public static final String MAT_KEY_FACTS_REPAIR = "MAT_KEY_FACTS_REPAIR";
    public static final String MAT_ORGANIZE_USER = "MAT_ORGANIZE_USER";
    public static final String MAT_ORGANIZE_CHUNK_USER = "MAT_ORGANIZE_CHUNK_USER";
    public static final String MAT_MERGE_USER = "MAT_MERGE_USER";
    public static final String MAT_KEY_FACTS_USER = "MAT_KEY_FACTS_USER";
    public static final String MAT_KEY_FACTS_REPAIR_USER = "MAT_KEY_FACTS_REPAIR_USER";
    public static final String MAT_DIGEST_USER = "MAT_DIGEST_USER";
    public static final String MAT_DIGEST_META = "MAT_DIGEST_META";
    public static final String MAT_TABLE_HINT = "MAT_TABLE_HINT";
    public static final String OCR_DEFAULT_USER = "OCR_DEFAULT_USER";

    public static final java.util.List<String> MATERIAL_ALIASES = java.util.List.of(
            OCR_DEFAULT,
            OCR_TABLE,
            OCR_CHAT,
            OCR_FORM,
            OCR_PHOTO,
            OCR_MIXED,
            LAYOUT_VL,
            MAT_ORGANIZE,
            MAT_MERGE,
            MAT_KEY_FACTS,
            MAT_KEY_FACTS_CONTRACT,
            MAT_KEY_FACTS_REPAIR,
            MAT_ORGANIZE_USER,
            MAT_ORGANIZE_CHUNK_USER,
            MAT_MERGE_USER,
            MAT_KEY_FACTS_USER,
            MAT_KEY_FACTS_REPAIR_USER,
            MAT_DIGEST_USER,
            MAT_DIGEST_META,
            MAT_TABLE_HINT,
            OCR_DEFAULT_USER);

    private CaseAnalysisPromptNodes() {}

    public static boolean isMaterialAlias(String alias) {
        return MATERIAL_ALIASES.contains(alias);
    }
}
