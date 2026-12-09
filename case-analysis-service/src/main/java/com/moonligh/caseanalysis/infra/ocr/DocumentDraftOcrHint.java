package com.moonligh.caseanalysis.infra.ocr;

/**
 * 文书起草 OCR 类型提示：有值时 {@link DashScopeVisionOcrClient} 走 OC1–OC7，
 * 不走案情分析版面 OCR。案情分析路径不要设置。
 */
public final class DocumentDraftOcrHint {

    private static final ThreadLocal<Integer> HOLDER = new ThreadLocal<>();

    private DocumentDraftOcrHint() {}

    public static void set(Integer documentType) {
        if (documentType == null) {
            HOLDER.remove();
            return;
        }
        HOLDER.set(documentType);
    }

    public static Integer current() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
