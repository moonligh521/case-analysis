package com.moonligh.caseanalysis.infra.caprompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisNodeContracts;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseAnalysisPromptCatalogTest {

    @Test
    void fallbackJdbcUrlGetsConnectAndSocketTimeouts() {
        assertEquals(
                "jdbc:mysql://127.0.0.1:3306/legal_admin?connectTimeout=8000&socketTimeout=20000",
                PromptFallbackCatalog.withMysqlTimeouts("jdbc:mysql://127.0.0.1:3306/legal_admin"));
        assertEquals(
                "jdbc:mysql://127.0.0.1:3306/legal_admin?useSSL=false&connectTimeout=8000&socketTimeout=20000",
                PromptFallbackCatalog.withMysqlTimeouts(
                        "jdbc:mysql://127.0.0.1:3306/legal_admin?useSSL=false"));
        assertEquals(
                "jdbc:mysql://127.0.0.1:3306/legal_admin?socketTimeout=1",
                PromptFallbackCatalog.withMysqlTimeouts(
                        "jdbc:mysql://127.0.0.1:3306/legal_admin?socketTimeout=1"));
    }

    @Test
    void missingPublishedUsesPromptFallbackTableNotJava() {
        CaseAnalysisPromptCatalog catalog = catalogWithFallback(Map.of(
                PromptFallbackCatalog.key("case_analysis", "P00"), "全局P00稿",
                PromptFallbackCatalog.key("case_analysis", "P02"), "表内同步稿",
                PromptFallbackCatalog.key("case_analysis", "P04"), "表内争议焦点稿",
                PromptFallbackCatalog.key("case_analysis", "P05"), "表内争议分析稿"));

        String p02 = catalog.systemPrompt("P02", null, null);
        String p04 = catalog.systemPrompt("P04", "9000", "民间借贷纠纷");
        String p05 = catalog.systemPrompt("P05", "9000", "民间借贷纠纷");

        assertTrue(p02.startsWith("全局P00稿"));
        assertTrue(p02.contains("表内同步稿"));
        assertTrue(p02.contains("结构化约定"));
        assertTrue(p02.contains("attachmentDigest"));
        assertTrue(p04.contains("表内争议焦点稿"));
        assertTrue(p05.contains("表内争议分析稿"));
        assertTrue(p04.contains("已证明"));
        assertTrue(p04.contains("材料初步支持"));
        assertTrue(p04.contains("当事人主张"));
        assertTrue(p04.contains("待核"));
        assertTrue(p04.contains("冲突"));
        assertFalse(p02.contains("【事实强度措辞】"));
    }

    @Test
    void missingFallbackTableYieldsEmptyBodyKeepsSchema() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        String p02 = catalog.systemPrompt("P02", null, null);
        assertFalse(p02.contains("青梅智律案情同步助手"));
        assertTrue(p02.contains("结构化约定"));
        assertEquals("", catalog.materialPrompt("OCR_TABLE"));
    }

    @Test
    void outputSchemaFallsBackToContractsWhenDbEmpty() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());

        assertEquals(
                CaseAnalysisNodeContracts.outputSchema("P02"),
                catalog.outputSchema("P02", null, null));
        assertNotNull(catalog.outputSchema("P11", null, "离婚纠纷"));
        assertTrue(catalog.outputSchema("P06", "9000", "民间借贷纠纷").containsKey("properties"));
    }

    @Test
    void routeByCauseMatchesAdminRules() {
        assertEquals("CONTRACT", CaseAnalysisPromptCatalog.routeByCause(null, "房屋买卖合同纠纷"));
        assertEquals("CONTRACT", CaseAnalysisPromptCatalog.routeByCause(null, "民间借贷纠纷"));
        assertEquals("CONTRACT", CaseAnalysisPromptCatalog.routeByCause(null, "房屋租赁合同纠纷"));
        assertEquals("TORT", CaseAnalysisPromptCatalog.routeByCause(null, "机动车交通事故责任纠纷"));
        assertEquals("TORT", CaseAnalysisPromptCatalog.routeByCause(null, "人身损害赔偿纠纷"));
        assertEquals("FALLBACK", CaseAnalysisPromptCatalog.routeByCause(null, "离婚纠纷"));
        assertEquals("FALLBACK", CaseAnalysisPromptCatalog.routeByCause(null, null));
    }

    @Test
    void toNodePromptReadsModelIdOrFollowsGlobal() {
        Map<String, Object> with = new java.util.LinkedHashMap<>();
        with.put("segments", java.util.Map.of("roleTask", "x"));
        with.put("modelId", 8);
        assertEquals(8L, CaseAnalysisPromptCatalog.toNodePrompt(with).modelId());
        Map<String, Object> follow = new java.util.LinkedHashMap<>();
        follow.put("segments", java.util.Map.of("roleTask", "y"));
        assertEquals(null, CaseAnalysisPromptCatalog.toNodePrompt(follow).modelId());
    }

    @Test
    void packNodesUseCausePackWorkflow() {
        assertEquals("WF_P00", CaseAnalysisPromptCatalog.workflowForNode("P00", "CONTRACT"));
        assertEquals("WF_CONTRACT", CaseAnalysisPromptCatalog.workflowForNode("P01", "CONTRACT"));
        assertEquals("WF_CONTRACT", CaseAnalysisPromptCatalog.workflowForNode("P03", "CONTRACT"));
        assertEquals("WF_CONTRACT", CaseAnalysisPromptCatalog.workflowForNode("P04", "CONTRACT"));
        assertEquals("WF_TORT", CaseAnalysisPromptCatalog.workflowForNode("P07", "TORT"));
        assertEquals("WF_FALLBACK", CaseAnalysisPromptCatalog.workflowForNode("P11", "FALLBACK"));
        assertEquals("WF_CONTRACT", CaseAnalysisPromptCatalog.workflowForRoute("CONTRACT"));
    }

    @Test
    void p04DefaultsToFaruiPlus() {
        assertEquals(null, PromptNodeDefaultModels.bailianName("P04"));
        assertEquals(null, PromptNodeDefaultModels.bailianName("P07"));
        assertEquals(null, PromptNodeDefaultModels.bailianName("P03"));
    }

    @Test
    void materialPromptFallsBackToTableWhenPublishedMissing() {
        CaseAnalysisPromptCatalog catalog = catalogWithFallback(Map.of(
                PromptFallbackCatalog.key("material", "OCR_TABLE"), "表内表格识别稿 Markdown 表格",
                PromptFallbackCatalog.key("material", "OCR_CHAT"), "表内聊天截图稿",
                PromptFallbackCatalog.key("material", "OCR_FORM"), "表内票据稿",
                PromptFallbackCatalog.key("material", "OCR_PHOTO"), "表内印章稿",
                PromptFallbackCatalog.key("material", "OCR_DEFAULT"), "表内全部可见文字",
                PromptFallbackCatalog.key("material", "LAYOUT_VL"), "表内 pageKind",
                PromptFallbackCatalog.key("material", "MAT_ORGANIZE"), "表内法律材料整理助手",
                PromptFallbackCatalog.key("material", "MAT_MERGE"), "表内分块整理稿合并"));

        assertTrue(catalog.materialPrompt("OCR_TABLE").contains("Markdown 表格"));
        assertTrue(catalog.materialPrompt("OCR_CHAT").contains("聊天截图"));
        assertTrue(catalog.materialPrompt("OCR_FORM").contains("票据"));
        assertTrue(catalog.materialPrompt("OCR_PHOTO").contains("印章"));
        assertTrue(catalog.materialPrompt("OCR_DEFAULT").contains("全部可见文字"));
        assertTrue(catalog.materialPrompt("LAYOUT_VL").contains("pageKind"));
        assertTrue(catalog.materialPrompt("MAT_ORGANIZE").contains("法律材料整理助手"));
        assertTrue(catalog.materialPrompt("MAT_MERGE").contains("分块整理稿合并"));
        assertFalse(catalog.materialPrompt("OCR_TABLE").contains("结构化约定"));
        assertEquals("WF_MATERIAL", CaseAnalysisPromptCatalog.workflowForNode("OCR_TABLE", "CONTRACT"));
        assertEquals("WF_MATERIAL", CaseAnalysisPromptCatalog.workflowForNode("MAT_ORGANIZE", "TORT"));
    }

    @Test
    void documentDraftReadsSystemWithoutTemplateBody() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        catalog.applySnapshot(Map.of(
                "WF_DOCUMENT_DRAFT",
                Map.of(
                        "DT1",
                        new CaseAnalysisPromptCatalog.NodePrompt("生成民事起诉状正文。", Map.of())),
                "WF_DOCUMENT_TEMPLATE",
                Map.of(
                        "TM1",
                        new CaseAnalysisPromptCatalog.NodePrompt(
                                "",
                                Map.of(),
                                null,
                                "【结构要求】当事人、诉讼请求、事实和理由"))));

        assertEquals("生成民事起诉状正文。", catalog.documentDraftSystem(1));
        assertTrue(catalog.documentDraftTemplate(1).contains("结构要求"));
        assertEquals("", catalog.documentDraftSystem(2));
        assertEquals("", catalog.documentDraftTemplate(2));
        assertEquals("WF_DOCUMENT_DRAFT", CaseAnalysisPromptCatalog.workflowForNode("DT1", null));
        assertEquals("WF_DOCUMENT_TEMPLATE", CaseAnalysisPromptCatalog.workflowForNode("TM1", null));
        assertEquals("WF_DOCUMENT_OCR", CaseAnalysisPromptCatalog.workflowForNode("OC1", null));
    }

    @Test
    void documentOcrReadsTypedPromptIndependentOfMaterial() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        catalog.applySnapshot(Map.of(
                "WF_DOCUMENT_OCR",
                Map.of(
                        "OC1",
                        new CaseAnalysisPromptCatalog.NodePrompt("起诉状 OCR 稿", Map.of()),
                        "OC4",
                        new CaseAnalysisPromptCatalog.NodePrompt("通用文书 OCR 稿", Map.of())),
                "WF_MATERIAL",
                Map.of("OCR_DEFAULT", new CaseAnalysisPromptCatalog.NodePrompt("版面通用文字识别", Map.of()))));

        assertEquals("起诉状 OCR 稿", catalog.documentOcrPrompt(1));
        assertEquals("通用文书 OCR 稿", catalog.documentOcrPrompt(null));
        assertEquals("通用文书 OCR 稿", catalog.documentOcrPrompt(99));
        assertEquals("", catalog.documentOcrPrompt(2));
        assertEquals("版面通用文字识别", catalog.materialPrompt("OCR_DEFAULT"));
        assertEquals("WF_DOCUMENT_OCR", CaseAnalysisPromptCatalog.workflowForNode("OC7", null));
    }

    @Test
    void documentDraftTemplateFallsBackToPromptFallbackWhenAgentEmpty() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        PromptFallbackCatalog table = new PromptFallbackCatalog(props);
        table.applySnapshot(Map.of(
                PromptFallbackCatalog.key("document_template", "TM1"), "fallback起诉状模版正文"));
        CaseAnalysisPromptCatalog catalog =
                new CaseAnalysisPromptCatalog(props, new ObjectMapper(), table);
        catalog.applySnapshot(Map.of());
        assertEquals("fallback起诉状模版正文", catalog.documentDraftTemplate(1));
    }

    @Test
    void toNodePromptSkipsTemplateBodyInSystem() {
        Map<String, Object> node = new java.util.LinkedHashMap<>();
        node.put("code", "DT1");
        node.put("segments", java.util.Map.of(
                "roleTask", "起草起诉状",
                "templateBody", "模版正文不应进入 system"));
        CaseAnalysisPromptCatalog.NodePrompt prompt = CaseAnalysisPromptCatalog.toNodePrompt(node, true, "");
        assertEquals("起草起诉状", prompt.system());
        assertEquals("模版正文不应进入 system", prompt.templateBody());
        assertFalse(prompt.system().contains("模版正文"));
    }

    @Test
    void materialPromptUsesWfMaterialCurrentWithoutP00OrSchema() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        catalog.applySnapshot(Map.of(
                "WF_MATERIAL",
                Map.of(
                        "OCR_TABLE",
                        new CaseAnalysisPromptCatalog.NodePrompt("库内表格识别稿", Map.of()),
                        "MAT_ORGANIZE",
                        new CaseAnalysisPromptCatalog.NodePrompt("库内整理稿", Map.of()))));

        assertEquals("库内表格识别稿", catalog.materialPrompt("OCR_TABLE"));
        assertEquals("库内整理稿", catalog.materialPrompt("MAT_ORGANIZE"));
        assertEquals("", catalog.materialPrompt("OCR_CHAT"));
    }

    @Test
    void materialSnapshotMergesParentProcessRules() {
        Map<String, Object> parentNode = new java.util.LinkedHashMap<>();
        parentNode.put("segments", Map.of("roleTask", "基础OCR", "processRules", ""));
        Map<String, Object> childNode = new java.util.LinkedHashMap<>();
        childNode.put("parentAlias", "OCR_DEFAULT");
        childNode.put("segments", Map.of("roleTask", "", "processRules", "表格差异"));
        CaseAnalysisPromptCatalog catalog = catalogWithMaterialNodes(Map.of(
                "OCR_DEFAULT", parentNode,
                "OCR_TABLE", childNode));
        PromptSnapshot snap = catalog.materialSnapshot(
                "OCR_TABLE",
                "",
                Map.of("file_name", "a.pdf", "page_no", "1", "page_total", "3", "layout_kind", "TABLE"));
        assertTrue(snap.systemPrompt().contains("基础OCR"));
        assertTrue(snap.systemPrompt().contains("表格差异"));
    }

    @Test
    void materialUserPromptUsesRoleTaskAsTemplate() {
        Map<String, Object> userNode = new java.util.LinkedHashMap<>();
        userNode.put("segments", Map.of("roleTask", "【文件】{{file_name}}\n{{confirmed_text}}"));
        userNode.put("inputKeys", List.of("file_name", "confirmed_text"));
        CaseAnalysisPromptCatalog catalog = catalogWithMaterialNodes(Map.of("MAT_ORGANIZE_USER", userNode));
        String user = catalog.materialUserPrompt(
                "MAT_ORGANIZE_USER", Map.of("file_name", "x.pdf", "confirmed_text", "原文"));
        assertEquals("【文件】x.pdf\n原文", user);
    }

    @Test
    void productionStrictThrowsWhenSystemMissing() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        props.setProductionStrict(true);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        org.junit.jupiter.api.Assertions.assertThrows(
                PromptNotPublishedException.class,
                () -> catalog.materialSnapshot("OCR_TABLE", "", Map.of()));
    }

    @Test
    void skipsEmptyPublishedDocumentNodes() {
        CaseAnalysisPromptCatalog.NodePrompt empty = new CaseAnalysisPromptCatalog.NodePrompt("", Map.of());
        assertFalse(CaseAnalysisPromptCatalog.shouldCachePublishedNode("WF_DOCUMENT_DRAFT", empty));
        assertFalse(CaseAnalysisPromptCatalog.shouldCachePublishedNode("WF_DOCUMENT_OCR", empty));
        CaseAnalysisPromptCatalog.NodePrompt filled = new CaseAnalysisPromptCatalog.NodePrompt("起草起诉状", Map.of());
        assertTrue(CaseAnalysisPromptCatalog.shouldCachePublishedNode("WF_DOCUMENT_DRAFT", filled));
        CaseAnalysisPromptCatalog.NodePrompt template =
                new CaseAnalysisPromptCatalog.NodePrompt("", Map.of(), null, "模版正文");
        assertTrue(CaseAnalysisPromptCatalog.shouldCachePublishedNode("WF_DOCUMENT_TEMPLATE", template));
        assertTrue(CaseAnalysisPromptCatalog.shouldCachePublishedNode("WF_CONTRACT", empty));
    }

    private static CaseAnalysisPromptCatalog catalogWithMaterialNodes(Map<String, Map<String, Object>> nodes) {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog catalog = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        Map<String, CaseAnalysisPromptCatalog.NodePrompt> converted = new HashMap<>();
        for (Map.Entry<String, Map<String, Object>> e : nodes.entrySet()) {
            converted.put(
                    e.getKey(),
                    CaseAnalysisPromptCatalog.toNodePrompt(e.getValue(), true, "", "", null, nodes));
        }
        catalog.applySnapshot(Map.of("WF_MATERIAL", converted));
        return catalog;
    }

    private static CaseAnalysisPromptCatalog catalogWithFallback(Map<String, String> fallback) {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        PromptFallbackCatalog table = new PromptFallbackCatalog(props);
        table.applySnapshot(fallback);
        return new CaseAnalysisPromptCatalog(props, new ObjectMapper(), table);
    }
}
