package com.moonligh.caseanalysis.service.citation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.citation.CitationCheckResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.SharedLlmPromptNodes;
import com.moonligh.caseanalysis.infra.rag.StatuteArticleLookup;
import com.moonligh.caseanalysis.service.chat.support.AiChatClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CitationValidatorImplTest {

    @Mock
    private StatuteArticleLookup statuteArticleLookup;
    @Mock
    private AiChatClient aiChatClient;
    @Mock
    private CaseAnalysisPromptCatalog promptCatalog;

    private CitationValidatorImpl validator;

    @BeforeEach
    void setUp() {
        validator = new CitationValidatorImpl(statuteArticleLookup, aiChatClient, promptCatalog);
        lenient().when(promptCatalog.sharedPrompt(SharedLlmPromptNodes.CITATION_PURIFY)).thenReturn("净化系统");
        lenient().when(promptCatalog.sharedPrompt(eq(SharedLlmPromptNodes.CITATION_PURIFY_USER), any(Map.class)))
                .thenAnswer(inv -> {
                    Map<String, String> vars = inv.getArgument(1);
                    return "valid=" + vars.get("valid") + "\ninvalid=" + vars.get("invalid")
                            + "\ncontent=" + vars.get("content");
                });
    }

    @Test
    void withRefsOnlyAcceptsListCitations() {
        DocumentPanelItem allowed = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第六百二十六条", "买受人应当支付价款", null);
        String content = """
                依据《中华人民共和国民法典》第六百二十六条之规定，被告应付款。
                参照《中华人民共和国民法典》第六百七十六条之规定，应支付逾期利息。
                """;
        when(aiChatClient.chat(eq(LlmCallStageEnum.DRAFT_CITATION_CLEAN), anyString(), anyString())).thenReturn(
                "依据《中华人民共和国民法典》第六百二十六条之规定，被告应付款。应支付逾期利息。");

        CitationCheckResult result = validator.validateAndPurify(content, List.of(allowed));

        assertFalse(result.isPassed());
        assertTrue(result.isContentPurified());
        assertEquals(2, result.getItems().size());
        assertTrue(result.getItems().get(0).isValid());
        assertFalse(result.getItems().get(1).isValid());
        assertEquals("不在本次可用法律依据列表中", result.getItems().get(1).getReason());
        verify(statuteArticleLookup, never()).exists(anyString(), anyString());
    }

    @Test
    void withoutRefsFallsBackToLookup() {
        String content = "依据《中华人民共和国民法典》第五百七十七条之规定，应承担违约责任。";
        when(statuteArticleLookup.exists("中华人民共和国民法典", "五百七十七")).thenReturn(true);

        CitationCheckResult result = validator.validateAndPurify(content, List.of());

        assertTrue(result.isPassed());
        assertFalse(result.isContentPurified());
        verify(statuteArticleLookup).exists("中华人民共和国民法典", "五百七十七");
    }

    @Test
    void semanticConflictWhenOverdueInterestCitesInterestIntoPrincipal() {
        DocumentPanelItem art28 = DocumentPanelItem.statute(
                "最高人民法院关于审理民间借贷案件适用法律若干问题的规定",
                "第二十八条",
                "借贷双方对前期借款本息结算后将利息计入后期借款本金并重新出具债权凭证……",
                null);
        String content = "因双方未约定逾期利率，依据《最高人民法院关于审理民间借贷案件适用法律若干问题的规定》第二十八条之规定，"
                + "原告有权主张逾期利息按LPR计算。";
        when(aiChatClient.chat(eq(LlmCallStageEnum.DRAFT_CITATION_CLEAN), anyString(), anyString())).thenReturn(
                "因双方未约定逾期利率，原告有权主张逾期利息按LPR计算。");

        CitationCheckResult result = validator.validateAndPurify(content, List.of(art28));

        assertFalse(result.isPassed());
        assertTrue(result.isContentPurified());
        assertFalse(result.getItems().get(0).isValid());
        assertTrue(result.getItems().get(0).getReason().contains("逾期利息")
                || result.getItems().get(0).getReason().contains("利息转入本金"));
    }

    @Test
    void rejectsRolloverArticleStuckWithGenericBoilerplate() {
        DocumentPanelItem art28 = DocumentPanelItem.statute(
                "最高人民法院关于审理民间借贷案件适用法律若干问题的规定",
                "第二十八条",
                "借贷双方对前期借款本息结算后将利息计入后期借款本金并重新出具债权凭证",
                null);
        String content = """
                原告主张逾期利息按贷款市场报价利率计算。
                根据《最高人民法院关于审理民间借贷案件适用法律若干问题的规定》第二十八条之规定，依法成立的合同（或法律关系）受法律保护，当事人应当按照约定全面履行自己的义务。
                综上，请支持诉请。
                """;
        when(aiChatClient.chat(eq(LlmCallStageEnum.DRAFT_CITATION_CLEAN), anyString(), anyString())).thenReturn(
                "原告主张逾期利息按贷款市场报价利率计算。\n综上，请支持诉请。");

        CitationCheckResult result = validator.validateAndPurify(content, List.of(art28));

        assertFalse(result.isPassed());
        assertFalse(result.getItems().get(0).isValid());
    }

    @Test
    void extractsParagraphAndItemInArticleNo() {
        DocumentPanelItem allowed = DocumentPanelItem.statute(
                "最高人民法院关于审理民间借贷案件适用法律若干问题的规定",
                "第二十九条",
                "未约定逾期利率或者约定不明的，人民法院可以区分不同情况处理："
                        + "（一）既未约定借期内利率，也未约定逾期利率，出借人主张借款人自逾期还款之日起承担逾期还款违约责任的，人民法院应予支持；",
                null);
        String content = "依据《最高人民法院关于审理民间借贷案件适用法律若干问题的规定》第二十九条第二款第一项之规定，"
                + "原告有权主张逾期利息。";

        CitationCheckResult result = validator.validateAndPurify(content, List.of(allowed));

        assertTrue(result.isPassed());
        assertEquals("第二十九条第二款第一项", result.getItems().get(0).getArticleNo());
    }
}
