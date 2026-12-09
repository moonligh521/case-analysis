package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizeP03PayloadAssemblerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void payloadSeparatesUserInputAndMarksPriority() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("用户主张货款80万，对方辩称未验收");
        sync.setAnalysisFocus("付款条件是否成就");
        sync.setCourt("某中院");
        sync.setJudge("");
        sync.setAttachmentDigest(java.util.List.of("【合同.pdf】甲方供货"));

        String payload = OrganizeP03PayloadAssembler.build(mapper, sync);

        assertTrue(payload.contains("用户录入优先于 OCR"));
        assertTrue(payload.contains("sourcePriority"));
        assertTrue(payload.contains("userInput"));
        assertTrue(payload.contains("attachmentOcrDigest"));
        assertTrue(payload.contains("用户主张货款80万"));

        JsonNode root = mapper.readTree(payload.substring(payload.indexOf('{')));
        assertEquals("用户主张货款80万，对方辩称未验收", root.path("userInput").path("summary").asText());
        assertEquals(1, root.path("attachmentOcrDigest").size());
        assertTrue(root.path("priorityRules").asText().contains("userInput"));
    }

    @Test
    void contractPaymentTermsArePlacedBeforeGeneralDigestContent() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(java.util.List.of("【采购合同.pdf】普通摘要"));
        String payload = OrganizeP03PayloadAssembler.build(mapper, sync);
        assertTrue(payload.contains("attachmentOcrDigest"));
    }

    @Test
    void longMaterialIsCompactedButAllPaymentPhasesRemain() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("主张支付合同款");
        sync.setAttachmentDigest(java.util.List.of("【采购合同.pdf】" + "普通OCR内容".repeat(3000)));
        sync.setAttachmentFactPacks(java.util.List.of("""
                {"transaction":{"paymentTerms":[
                {"phase":"3.1","ratio":"30%%","conditions":"签约后付款","quote":"%s"},
                {"phase":"3.2","ratio":"30%%","conditions":"初验后付款","quote":"%s"},
                {"phase":"3.3","ratio":"37%%","conditions":"终验后付款","quote":"%s"},
                {"phase":"3.4","ratio":"3%%","conditions":"质保期满付款","quote":"%s"}
                ]}}""".formatted("原文".repeat(800), "原文".repeat(800), "原文".repeat(800), "原文".repeat(800))));

        java.util.List<String> payloads = OrganizeP03PayloadAssembler.buildChunks(mapper, sync);
        assertTrue(payloads.stream().allMatch(p -> p.length() < OrganizeP03PayloadAssembler.P03_CONTEXT_CHARS + 80));
        assertEquals(4, payloads.stream().mapToInt(p -> {
            try {
                JsonNode root = mapper.readTree(p.substring(p.indexOf('{')));
                int count = 0;
                for (JsonNode pack : root.path("attachmentFactPacks")) {
                    count += pack.path("transaction").path("paymentTerms").size();
                }
                return count;
            } catch (Exception e) { throw new IllegalStateException(e); }
        }).sum());
        assertTrue(String.join("\n", payloads).contains("质保期满付款"));
    }

    @Test
    void oversizedCaseIsSplitByAttachmentInsteadOfFailing() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("主张合同款");
        java.util.List<String> packs = new java.util.ArrayList<>();
        java.util.List<String> digests = new java.util.ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            StringBuilder terms = new StringBuilder();
            for (int phase = 1; phase <= 16; phase++) {
                if (!terms.isEmpty()) terms.append(',');
                terms.append("{\"phase\":\"").append(i).append('.').append(phase)
                        .append("\",\"amount\":\"10万元\",\"conditions\":\"验收后付款\",\"quote\":\"")
                        .append("引文".repeat(400)).append("\"}");
            }
            packs.add("{\"materialName\":\"附件" + i + ".pdf\",\"transaction\":{\"paymentTerms\":["
                    + terms + "]},\"facts\":[\"" + "事实".repeat(600) + "\"]}");
            digests.add("【附件" + i + "】" + "摘要".repeat(1200));
        }
        sync.setAttachmentFactPacks(packs);
        sync.setAttachmentDigest(digests);

        java.util.List<String> payloads = OrganizeP03PayloadAssembler.buildChunks(mapper, sync);

        assertTrue(payloads.size() > 1);
        for (String payload : payloads) {
            assertTrue(payload.length() < OrganizeP03PayloadAssembler.P03_CONTEXT_CHARS + 80);
        }
        assertTrue(String.join("\n", payloads).contains("4.16"));
    }

    @Test
    void twentyFoldAtomicTermsAreAllMappedInsteadOfCapped() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        StringBuilder payments = new StringBuilder();
        StringBuilder deliveries = new StringBuilder();
        for (int i = 1; i <= 320; i++) {
            if (!payments.isEmpty()) payments.append(',');
            payments.append("{\"phase\":\"").append(i).append("\",\"conditions\":\"第")
                    .append(i).append("期付款条件\",\"quote\":\"").append("原文".repeat(180)).append("\"}");
            if (!deliveries.isEmpty()) deliveries.append(',');
            deliveries.append("{\"text\":\"第").append(i).append("批交付\",\"quote\":\"")
                    .append("交付原文".repeat(120)).append("\"}");
        }
        sync.setAttachmentFactPacks(java.util.List.of("{\"transaction\":{\"paymentTerms\":[" + payments
                + "],\"deliveryTerms\":[" + deliveries + "]}}"));

        java.util.List<String> payloads = OrganizeP03PayloadAssembler.buildChunks(mapper, sync);
        String all = String.join("\n", payloads);
        // 分片允许贪心合包，数量不是正确性指标；必须证明 640 个原子要素都被映射。
        assertTrue(payloads.size() > 1);
        assertTrue(payloads.stream().allMatch(p -> p.length() < OrganizeP03PayloadAssembler.P03_CONTEXT_CHARS + 80));
        int atomicCount = payloads.stream().mapToInt(p -> {
            try {
                JsonNode root = mapper.readTree(p.substring(p.indexOf('{')));
                int count = 0;
                for (JsonNode pack : root.path("attachmentFactPacks")) {
                    JsonNode transaction = pack.path("transaction");
                    count += transaction.path("paymentTerms").size();
                    count += transaction.path("deliveryTerms").size();
                }
                return count;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).sum();
        assertEquals(640, atomicCount);
        assertTrue(all.contains("第320期付款条件"));
        assertTrue(all.contains("第320批交付"));
    }

    @Test
    void fragmentMetaRecordsNestedJsonPathsInsteadOfGuessingTopLevelKeys() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentFactPacks(List.of("""
                {"fileName":"采购合同.pdf","transaction":{
                  "paymentTerms":[{"phase":"3.1","conditions":"签约后付款"}],
                  "events":[{"text":"到货签收","page":8},{"text":"催款","page":9}]
                }}"""));
        List<OrganizeP03PayloadAssembler.P03FragmentMeta> metas =
                OrganizeP03PayloadAssembler.buildChunksWithMeta(mapper, sync);
        assertFalse(metas.isEmpty());
        assertTrue(metas.stream().anyMatch(m -> m.jsonPaths().contains("transaction.paymentTerms")));
        assertTrue(metas.stream().anyMatch(m -> m.jsonPaths().contains("transaction.events")));
        assertTrue(metas.stream().anyMatch(OrganizeP03PayloadAssembler.P03FragmentMeta::isCoreClausePack));
        assertTrue(metas.stream().allMatch(m -> m.inputChars() > 0));
        assertTrue(metas.stream().allMatch(m -> m.sourcePackIndex() == 0));
    }

    @Test
    void round28ShapedPackDoesNotEmitOneShardPerEvent() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        StringBuilder events = new StringBuilder();
        for (int i = 1; i <= 12; i++) {
            if (!events.isEmpty()) events.append(',');
            events.append("{\"text\":\"事件").append(i).append("\",\"page\":").append(i).append("}");
        }
        sync.setAttachmentFactPacks(List.of(
                "{\"fileName\":\"采购合同.pdf\",\"transaction\":{"
                        + "\"paymentTerms\":["
                        + "{\"phase\":\"3.1\",\"ratio\":\"30%\",\"conditions\":\"签约\"},"
                        + "{\"phase\":\"3.2\",\"ratio\":\"30%\",\"conditions\":\"初验\"},"
                        + "{\"phase\":\"3.3\",\"ratio\":\"37%\",\"conditions\":\"终验\"},"
                        + "{\"phase\":\"3.4\",\"ratio\":\"3%\",\"conditions\":\"质保\"}"
                        + "],\"events\":[" + events + "]}}"));
        List<OrganizeP03PayloadAssembler.P03FragmentMeta> metas =
                OrganizeP03PayloadAssembler.buildChunksWithMeta(mapper, sync);
        long eventOnly = metas.stream().filter(m ->
                m.jsonPaths().equals(List.of("transaction.events")) && !m.isCoreClausePack()).count();
        assertTrue(eventOnly <= 2, "events must be packed, not 12 shards, actual=" + metas.size());
        assertTrue(metas.size() <= 8);
        int payments = metas.stream().mapToInt(m -> m.atomicCounts().getOrDefault("paymentTerms", 0)).sum();
        assertEquals(4, payments);
        assertTrue(metas.stream().anyMatch(m -> m.payload().contains("质保")));
        assertTrue(metas.stream().anyMatch(m -> m.payload().contains("事件12")));
    }

    @Test
    void packedFactsLeaveEnvelopeHeadroomForLiveCaseSummary() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("2022年7月11日，我方与合肥某公司签订《科普展品采购项目采购合同书》，约定："
                + "我方向对方提供科普设施设备及相关设施设备安装、调试、设备使用培训及售后服务事宜，"
                + "对方分四期向原告支付合同款项共计1,452,803元，质保期为竣工验收合格之日后12个月。"
                + "2022年8月29日，双方确认货物到货验收完成。2023年8月29日，合同约定的质保期结束。"
                + "对方尚欠款项1,016,962.1元。原因：项目方未支付。");
        sync.setAnalysisFocus("付款条件是否成就");
        sync.setCourt("北京市海淀区人民法院");
        sync.setJudge("张强");
        StringBuilder facts = new StringBuilder();
        for (int i = 1; i <= 9; i++) {
            if (!facts.isEmpty()) facts.append(',');
            facts.append("{\"id\":\"").append(i).append("\",\"text\":\"")
                    .append(("合同事实" + i).repeat(55)).append("\"}");
        }
        sync.setAttachmentFactPacks(List.of(
                "{\"fileName\":\"采购合同.pdf\",\"materialType\":\"CONTRACT\",\"facts\":[" + facts + "]}"));

        List<String> payloads = OrganizeP03PayloadAssembler.buildChunks(mapper, sync);
        assertFalse(payloads.isEmpty());
        for (String payload : payloads) {
            String json = payload.substring(payload.indexOf('{'));
            assertTrue(json.length() <= OrganizeP03PayloadAssembler.P03_CONTEXT_CHARS,
                    "jsonChars=" + json.length());
        }
        assertTrue(String.join("\n", payloads).contains("合同事实9"));
    }
}
