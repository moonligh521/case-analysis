package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class MaterialCandidateWindowsTest {

    @Test
    void contractCandidateWindowsPreferLegalThemesAndCapCount() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 36; i++) {
            sb.append("【附件：采购合同.pdf｜第 ").append(i).append("/36 页】\n");
            if (i == 1) {
                sb.append("甲方：合肥有限公司 乙方：苏州有限公司 签订日期：2022年7月11日\n");
            } else if (i == 2) {
                sb.append("合同价款共计：¥1,452,803.00元 分四期支付\n");
            } else if (i == 3) {
                sb.append("付款：预付款 30% 到货验收后支付\n");
            } else if (i == 8) {
                sb.append("质保期为竣工验收合格之日起 12 个月\n");
            } else if (i == 12) {
                sb.append("违约责任 解除合同 争议解决\n");
            } else if (i >= 20 && i <= 30) {
                sb.append("技术参数 LED 模组规格说明书 尺寸材质\n");
            } else {
                sb.append("一般条款说明\n");
            }
        }
        MaterialCandidateWindows.Selection sel = MaterialCandidateWindows.select(
                sb.toString(),
                MaterialTypeRouter.MaterialType.CONTRACT,
                16000,
                4,
                8);
        assertFalse(sel.windows().isEmpty());
        assertTrue(sel.windows().size() <= 4);
        String joined = sel.windows().stream()
                .map(MaterialCandidateWindows.Window::text)
                .collect(Collectors.joining());
        assertTrue(joined.contains("1,452,803") || joined.contains("价款"));
        assertTrue(joined.contains("付款") || joined.contains("支付"));
        assertTrue(sel.coveredThemes().contains(MaterialCandidateWindows.Theme.AMOUNT)
                || sel.coveredThemes().contains(MaterialCandidateWindows.Theme.PAYMENT));
        long specWindows = sel.windows().stream()
                .filter(w -> w.text().contains("LED 模组") && !w.text().contains("价款"))
                .count();
        assertTrue(specWindows <= 1);
    }

    @Test
    void contractForcesBuriedAmountPageWhenThemeMissing() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 20; i++) {
            sb.append("【附件：合同.pdf｜第 ").append(i).append("/20 页】\n");
            if (i == 1) {
                sb.append("甲方：甲公司 乙方：乙公司\n");
            } else if (i == 15) {
                sb.append("合同价款共计：¥1,452,803.00元 分四期支付预付款\n");
            } else if (i >= 5 && i <= 12) {
                sb.append("技术参数 LED 模组规格说明书 尺寸材质\n");
            } else {
                sb.append("一般条款说明文字\n");
            }
        }
        MaterialCandidateWindows.Selection sel = MaterialCandidateWindows.select(
                sb.toString(),
                MaterialTypeRouter.MaterialType.CONTRACT,
                9000,
                3,
                8);
        String joined = sel.windows().stream()
                .map(MaterialCandidateWindows.Window::text)
                .collect(Collectors.joining());
        assertTrue(joined.contains("1,452,803"), "buried amount page must enter windows");
        assertTrue(sel.coveredThemes().contains(MaterialCandidateWindows.Theme.AMOUNT)
                || sel.coveredThemes().contains(MaterialCandidateWindows.Theme.PAYMENT));
    }
}
