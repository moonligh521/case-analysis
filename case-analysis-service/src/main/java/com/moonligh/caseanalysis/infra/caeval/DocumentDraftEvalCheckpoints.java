package com.moonligh.caseanalysis.infra.caeval;

/**
 * 文书起草旁路评测点：11–17 提示词、18–24 模版、25–31 OCR。
 */
public final class DocumentDraftEvalCheckpoints {

    private DocumentDraftEvalCheckpoints() {}

    public static Integer prompt(Integer documentType) {
        return lane(documentType, 10);
    }

    public static Integer template(Integer documentType) {
        return lane(documentType, 17);
    }

    public static Integer ocr(Integer documentType) {
        return lane(documentType, 24);
    }

    /** 案情分析 1–10 可匹配 checkpoint=0 的全局样例；文书起草必须精确匹配。 */
    public static boolean useGlobalSample(int checkpoint) {
        return checkpoint >= 1 && checkpoint <= 10;
    }

    private static Integer lane(Integer documentType, int offset) {
        if (documentType == null || documentType < 1 || documentType > 7) {
            return null;
        }
        return offset + documentType;
    }
}
