package com.moonligh.caseanalysis.infra.caprompt;

import com.moonligh.caseanalysis.domain.document.enums.DocumentTypeEnum;
import java.util.List;
import java.util.Map;

/**
 * 文书起草 Prompt / 模版 / OCR 中台编码。
 * <p>提示词：{@code WF_DOCUMENT_DRAFT} / DT1–DT7（domain=document_draft）。
 * 模版：{@code WF_DOCUMENT_TEMPLATE} / TM1–TM7（domain=document_template）。
 * OCR：{@code WF_DOCUMENT_OCR} / OC1–OC7（domain=document_ocr）。三者独立发布。
 */
public final class DocumentDraftPromptNodes {

    public static final String WF_DOCUMENT_DRAFT = "WF_DOCUMENT_DRAFT";
    public static final String WF_DOCUMENT_TEMPLATE = "WF_DOCUMENT_TEMPLATE";
    public static final String WF_DOCUMENT_OCR = "WF_DOCUMENT_OCR";
    public static final String DOMAIN = "document_draft";
    public static final String TEMPLATE_DOMAIN = "document_template";
    public static final String OCR_DOMAIN = "document_ocr";

    public static final String DT1 = "DT1";
    public static final String DT2 = "DT2";
    public static final String DT3 = "DT3";
    public static final String DT4 = "DT4";
    public static final String DT5 = "DT5";
    public static final String DT6 = "DT6";
    public static final String DT7 = "DT7";

    public static final String TM1 = "TM1";
    public static final String TM2 = "TM2";
    public static final String TM3 = "TM3";
    public static final String TM4 = "TM4";
    public static final String TM5 = "TM5";
    public static final String TM6 = "TM6";
    public static final String TM7 = "TM7";

    public static final String OC1 = "OC1";
    public static final String OC2 = "OC2";
    public static final String OC3 = "OC3";
    public static final String OC4 = "OC4";
    public static final String OC5 = "OC5";
    public static final String OC6 = "OC6";
    public static final String OC7 = "OC7";

    public static final List<String> DRAFT_ALIASES = List.of(DT1, DT2, DT3, DT4, DT5, DT6, DT7);
    public static final List<String> TEMPLATE_ALIASES = List.of(TM1, TM2, TM3, TM4, TM5, TM6, TM7);
    public static final List<String> OCR_ALIASES = List.of(OC1, OC2, OC3, OC4, OC5, OC6, OC7);

    private static final Map<Integer, String> TYPE_TO_PROMPT_ALIAS = Map.of(
            1, DT1, 2, DT2, 3, DT3, 4, DT4, 5, DT5, 6, DT6, 7, DT7);
    private static final Map<Integer, String> TYPE_TO_TEMPLATE_ALIAS = Map.of(
            1, TM1, 2, TM2, 3, TM3, 4, TM4, 5, TM5, 6, TM6, 7, TM7);
    private static final Map<Integer, String> TYPE_TO_OCR_ALIAS = Map.of(
            1, OC1, 2, OC2, 3, OC3, 4, OC4, 5, OC5, 6, OC6, 7, OC7);

    private DocumentDraftPromptNodes() {
    }

    public static boolean isDraftAlias(String alias) {
        return DRAFT_ALIASES.contains(alias);
    }

    public static boolean isTemplateAlias(String alias) {
        return TEMPLATE_ALIASES.contains(alias);
    }

    public static boolean isDocumentOcrAlias(String alias) {
        return OCR_ALIASES.contains(alias);
    }

    public static String aliasForDocumentType(Integer documentType) {
        if (documentType == null) {
            return DT4;
        }
        return TYPE_TO_PROMPT_ALIAS.getOrDefault(documentType, DT4);
    }

    public static String templateAliasForDocumentType(Integer documentType) {
        if (documentType == null) {
            return TM4;
        }
        return TYPE_TO_TEMPLATE_ALIAS.getOrDefault(documentType, TM4);
    }

    public static String ocrAliasForDocumentType(Integer documentType) {
        if (documentType == null) {
            return OC4;
        }
        return TYPE_TO_OCR_ALIAS.getOrDefault(documentType, OC4);
    }

    public static Integer documentTypeOf(String alias) {
        if (isDraftAlias(alias) || isTemplateAlias(alias) || isDocumentOcrAlias(alias)) {
            return Integer.parseInt(alias.substring(2));
        }
        return null;
    }

    public static String labelOf(String alias) {
        DocumentTypeEnum type = DocumentTypeEnum.getByCode(documentTypeOf(alias));
        return type == null ? alias : type.getDesc();
    }
}
