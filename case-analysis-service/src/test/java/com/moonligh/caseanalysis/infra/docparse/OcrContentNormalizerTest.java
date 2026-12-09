package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OcrContentNormalizerTest {

    @Test
    void stripsSaomiaoWangAlias() {
        String n = OcrContentNormalizer.normalize("扫描王\n合同价款壹佰万元\n");
        assertFalse(n.contains("扫描王"));
        assertTrue(n.contains("壹佰万元"));
    }

    @Test
    void stripsHtmlAndWatermark() {
        String raw = "<html><body><p>扫描全能王</p><p>Created</p><p>合同金额60000元</p></body></html>";
        String n = OcrContentNormalizer.normalize(raw);
        assertFalse(n.contains("<"));
        assertFalse(n.contains("扫描全能王"));
        assertTrue(n.contains("60000"));
        assertTrue(OcrContentNormalizer.countEffective(n) >= 8);
    }

    @Test
    void watermarkOnlyIsNotUseful() {
        String n = OcrContentNormalizer.normalize("扫描全能王\nCreated\n");
        assertFalse(OcrContentNormalizer.isUseful(n, 8));
        assertTrue(OcrContentNormalizer.countEffective(n) < 8);
    }

    @Test
    void stripsOcrCoordinateJson() {
        String raw = "[ {\"rotate_rect\": [300, 72, 7, 25, 90], \"text\": \"40/16\"}, {\"rotate_rect\": [320, 71, 6, 21, 90], \"text\": \"4G\"} ]";
        String n = OcrContentNormalizer.normalize(raw);
        assertFalse(n.contains("rotate_rect"));
        assertFalse(OcrContentNormalizer.isUseful(n, 8));
    }

    @Test
    void keepsNormalContractText() {
        String n = OcrContentNormalizer.normalize("甲方：某某公司\n乙方自愿退出需提前30天书面申请。");
        assertTrue(OcrContentNormalizer.isUseful(n, 8));
        assertTrue(n.contains("自愿退出"));
    }

    @Test
    void stripsChatFalsePrefixAndTableMeta() {
        String n = OcrContentNormalizer.normalize(
                "[时间不明] [未知]: 采购合同书\n【表】（图中无表格结构，为合同正文）根据民法典\n【表】无\n第一条 价款");
        assertFalse(n.contains("[时间不明]"));
        assertFalse(n.contains("【表】无"));
        assertTrue(n.contains("采购合同书"));
        assertTrue(n.contains("根据民法典") || n.contains("第一条"));
    }
}
