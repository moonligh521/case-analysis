package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class RecognitionUserWarningsTest {

    @Test
    void keepsAbnormalPageOnly() {
        String joined =
                "【缓存命中】相同文件内容（hash）+ 识别指纹已复用。 【异常页】第 1 页为空或未能识别出有效文字，已排除出摘要；请打开原件核对或手动补充。系统未编造这些页的内容。 文件共 25 页，本次仅识别前 20 页（maxPdfPages=20），其余请打开原件查看或拆分上传。 疑似同一专名变体：「查询机资」/「查询机配」，请对照原件确认（系统未自动改名） 部分页面未能完整识别，请结合原件核对模糊页。 异常页（空/未识别）：第 1 页，已排除出摘要；请打开原件查看或手动补充要点。";
        List<String> out = RecognitionUserWarnings.fromJoinedOrList(joined, null);
        assertEquals(1, out.size());
        assertTrue(out.get(0).startsWith("【异常页】"));
        assertFalse(out.get(0).contains("maxPdfPages"));
        assertFalse(out.get(0).contains("缓存"));
    }

    @Test
    void filtersList() {
        List<String> out = RecognitionUserWarnings.filter(List.of(
                "【缓存命中】x",
                "【异常页】第 2 页为空或未能识别出有效文字",
                "文件共 25 页，本次仅识别前 20 页（maxPdfPages=20）"));
        assertEquals(List.of("【异常页】第 2 页为空或未能识别出有效文字"), out);
    }
}
