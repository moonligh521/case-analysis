package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * M3 验收：合同纠纷2 五个附件的 OCR 文本、页码、表格与置信度相对迁移前基线保持一致，且不调用 P02。
 */
class ContractDispute2OcrArtifactBaselineTest {

    private final OcrArtifactAssembler assembler = new OcrArtifactAssembler();

    @Test
    void fiveAttachmentsPreserveTextPagesTablesAndConfidenceWithoutP02() throws IOException {
        Map<String, OcrArtifact> artifacts = new LinkedHashMap<>();
        artifacts.put(
                "采购合同.pdf",
                assembler.fromRecognition(
                        ContractDispute2OcrBaselineFixture.CONTRACT_ID,
                        "v1",
                        ContractDispute2OcrBaselineFixture.contract()));
        artifacts.put(
                "催款项目信息表（合肥某公司）苏州创科.xlsx",
                assembler.fromRecognition(
                        ContractDispute2OcrBaselineFixture.COLLECTION_ID,
                        "v1",
                        ContractDispute2OcrBaselineFixture.collectionSheet()));
        artifacts.put(
                "酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf",
                assembler.fromRecognition(
                        ContractDispute2OcrBaselineFixture.JIUQUAN_ID,
                        "v1",
                        ContractDispute2OcrBaselineFixture.jiuquanAcceptance()));
        artifacts.put(
                "验收单.pdf",
                assembler.fromRecognition(
                        ContractDispute2OcrBaselineFixture.ACCEPTANCE_ID,
                        "v1",
                        ContractDispute2OcrBaselineFixture.arrivalAcceptance()));
        artifacts.put(
                "01案情介绍.txt",
                assembler.fromRecognition(
                        ContractDispute2OcrBaselineFixture.INTRO_ID,
                        "v1",
                        ContractDispute2OcrBaselineFixture.caseIntro()));

        assertEquals(5, artifacts.size());
        assertAssemblerDoesNotImportP02();

        OcrArtifact contract = artifacts.get("采购合同.pdf");
        assertEquals(OcrStatus.SUCCEEDED, contract.status());
        assertEquals(36, contract.pages().size());
        assertEquals(36, contract.metrics().pageTotal());
        assertEquals(36, contract.metrics().pageSuccess());
        assertEquals(ContractDispute2OcrBaselineFixture.CONTRACT_CONFIDENCE, contract.metrics().meanConfidence());
        assertEquals("c48abc5a9dc58cd9554b826bb", contract.sourceHash());
        assertTrue(contract.page(1).text().contains("采购合同书"));
        assertTrue(contract.page(3).text().contains("435,840.90"));
        assertTrue(contract.page(3).text().contains("537,537.11"));
        assertTrue(contract.page(3).text().contains("43,584.09"));
        assertTrue(contract.page(36).text().contains("1,452,803.00"));
        for (int i = 0; i < contract.pages().size(); i++) {
            assertEquals(i + 1, contract.pages().get(i).pageNo());
            assertEquals(ContractDispute2OcrBaselineFixture.CONTRACT_CONFIDENCE, contract.pages().get(i).confidence());
        }

        OcrArtifact collection = artifacts.get("催款项目信息表（合肥某公司）苏州创科.xlsx");
        assertEquals(1, collection.metrics().pageTotal());
        assertEquals(1, collection.metrics().tableCount());
        assertEquals(ContractDispute2OcrBaselineFixture.COLLECTION_CONFIDENCE, collection.page(1).confidence());
        assertTrue(collection.page(1).text().contains("催款项目信息表"));
        assertTrue(collection.page(1).text().contains("1,016,962.10"));
        assertTrue(collection.page(1).tables().get(0).markdown().contains("1,016,962.10"));

        OcrArtifact jiuquan = artifacts.get("酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf");
        assertEquals(2, jiuquan.pages().size());
        assertEquals(2, jiuquan.metrics().pageTotal());
        assertTrue(jiuquan.metrics().cacheHit());
        assertTrue(jiuquan.page(1).text().contains("2022年9月24日"));
        assertTrue(jiuquan.page(2).text().contains("合格"));
        assertEquals(ContractDispute2OcrBaselineFixture.JIUQUAN_CONFIDENCE, jiuquan.page(1).confidence());

        OcrArtifact acceptance = artifacts.get("验收单.pdf");
        assertEquals(25, acceptance.pages().size());
        assertEquals(25, acceptance.metrics().pageTotal());
        assertTrue(acceptance.page(1).text().contains("到货验收单"));
        assertTrue(acceptance.page(1).tables().get(0).markdown().contains("高清弧形透明拼接屏"));
        assertEquals(ContractDispute2OcrBaselineFixture.ACCEPTANCE_CONFIDENCE, acceptance.page(1).confidence());
        assertEquals(1, acceptance.metrics().tableCount());

        OcrArtifact intro = artifacts.get("01案情介绍.txt");
        assertEquals(1, intro.pages().size());
        assertTrue(intro.page(1).text().contains("1,452,803"));
        assertTrue(intro.page(1).text().contains("1,016,962.1"));
        assertEquals(1.0, intro.page(1).confidence());
    }

    private static void assertAssemblerDoesNotImportP02() throws IOException {
        Path assembler = Path.of("src/main/java/com/moonligh/caseanalysis/infra/ocr/OcrArtifactAssembler.java");
        assertTrue(Files.isRegularFile(assembler), "assembler source missing: " + assembler.toAbsolutePath());
        String source = Files.readString(assembler);
        assertFalse(source.contains("caseanalysis"));
        assertFalse(source.contains("FactCompleteness"));
        assertFalse(source.contains("OrganizeStage"));
        assertFalse(source.contains("ContractPaymentPhase"));
        assertFalse(source.contains("CaseAnalysisResults"));
        assertFalse(source.contains("CaseOrganizeSnapshot"));
        assertFalse(source.contains("AttachmentEvidenceCatalog"));
    }
}
