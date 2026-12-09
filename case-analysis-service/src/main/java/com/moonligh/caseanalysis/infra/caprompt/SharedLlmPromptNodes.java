package com.moonligh.caseanalysis.infra.caprompt;

import com.moonligh.caseanalysis.domain.document.enums.DocumentTypeEnum;
import java.util.List;
import java.util.Map;

/**
 * 共享 LLM 提示词中台编码（正文在运营后台 / legal_prompt_fallback，不在本类）。
 * <p>工作流 {@code WF_SHARED}，domain={@code shared}。
 */
public final class SharedLlmPromptNodes {

    public static final String WF_SHARED = "WF_SHARED";
    public static final String DOMAIN = "shared";

    public static final String CHAT_SYSTEM = "CHAT_SYSTEM";
    public static final String POLISH_SYSTEM = "POLISH_SYSTEM";
    public static final String POLISH_USER = "POLISH_USER";
    public static final String DOC_REVISE_SYSTEM = "DOC_REVISE_SYSTEM";
    public static final String DOC_REVISE_SELECTION_SYSTEM = "DOC_REVISE_SELECTION_SYSTEM";
    public static final String SIDE_PANEL_EXPLAIN = "SIDE_PANEL_EXPLAIN";
    public static final String SIDE_PANEL_STATUTE_HINT = "SIDE_PANEL_STATUTE_HINT";
    public static final String SIDE_PANEL_CASE_HINT = "SIDE_PANEL_CASE_HINT";
    public static final String CITATION_PURIFY = "CITATION_PURIFY";
    public static final String CITATION_PURIFY_USER = "CITATION_PURIFY_USER";
    public static final String ISSUE_EXTRACT = "ISSUE_EXTRACT";

    public static final String CASE_PARSE_GENERAL = "CASE_PARSE_GENERAL";
    public static final String CASE_PARSE_COMPLAINT = "CASE_PARSE_COMPLAINT";
    public static final String CASE_PARSE_ANSWER = "CASE_PARSE_ANSWER";
    public static final String CASE_PARSE_LETTER = "CASE_PARSE_LETTER";
    public static final String CASE_PARSE_JURISDICTION = "CASE_PARSE_JURISDICTION";
    public static final String CASE_PARSE_EXTEND = "CASE_PARSE_EXTEND";
    public static final String CASE_PARSE_ENFORCEMENT = "CASE_PARSE_ENFORCEMENT";

    public static final List<String> SHARED_ALIASES = List.of(
            CHAT_SYSTEM,
            POLISH_SYSTEM,
            POLISH_USER,
            DOC_REVISE_SYSTEM,
            DOC_REVISE_SELECTION_SYSTEM,
            SIDE_PANEL_EXPLAIN,
            SIDE_PANEL_STATUTE_HINT,
            SIDE_PANEL_CASE_HINT,
            CITATION_PURIFY,
            CITATION_PURIFY_USER,
            ISSUE_EXTRACT,
            CASE_PARSE_GENERAL,
            CASE_PARSE_COMPLAINT,
            CASE_PARSE_ANSWER,
            CASE_PARSE_LETTER,
            CASE_PARSE_JURISDICTION,
            CASE_PARSE_EXTEND,
            CASE_PARSE_ENFORCEMENT);

    private static final Map<Integer, String> TYPE_TO_CASE_PARSE = Map.of(
            1, CASE_PARSE_COMPLAINT,
            2, CASE_PARSE_ANSWER,
            3, CASE_PARSE_LETTER,
            4, CASE_PARSE_GENERAL,
            5, CASE_PARSE_JURISDICTION,
            6, CASE_PARSE_EXTEND,
            7, CASE_PARSE_ENFORCEMENT);

    private SharedLlmPromptNodes() {}

    public static boolean isSharedAlias(String alias) {
        return SHARED_ALIASES.contains(alias);
    }

    public static String caseParseAlias(Integer documentType) {
        if (documentType == null) {
            return CASE_PARSE_GENERAL;
        }
        return TYPE_TO_CASE_PARSE.getOrDefault(documentType, CASE_PARSE_GENERAL);
    }

    public static String caseParseAlias(DocumentTypeEnum type) {
        return type == null ? CASE_PARSE_GENERAL : caseParseAlias(type.getCode());
    }
}
