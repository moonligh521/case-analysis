package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.DefaultUsage;

class LlmUsageSessionAccumulatorTest {

    @Test
    void accumulatesOnlyCaseAnalysisRowsWithSession() {
        LlmUsageSessionAccumulator acc = new LlmUsageSessionAccumulator();
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(10, 20), 1L));
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P04, LlmCallChannelEnum.TEXT_CHAT, "farui-plus",
                    new DefaultUsage(3, 7), 1L));
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.OCR_PAGE, LlmCallChannelEnum.MULTIMODAL, "vl",
                    new DefaultUsage(100, 0), 1L));
            return null;
        });
        LlmUsageSessionAccumulator.Snapshot snap = acc.snapshot("s1");
        assertEquals(2, snap.callCount());
        assertEquals(13, snap.promptTokens());
        assertEquals(27, snap.completionTokens());
        assertEquals(40, snap.totalTokens());
        assertEquals(1, snap.breakdown().get(203).calls());
        assertEquals(30, snap.breakdown().get(203).totalTokens());
    }

    @Test
    void ignoresRowsWithoutSession() {
        LlmUsageSessionAccumulator acc = new LlmUsageSessionAccumulator();
        acc.add(LlmUsageRecord.of(
                LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                new DefaultUsage(10, 20), 1L));
        assertNull(acc.snapshot("missing"));
        LlmUsageSessionAccumulator.Snapshot empty = acc.snapshot("s1");
        assertNull(empty);
    }

    @Test
    void accumulatesDocumentDraftStagesWithSession() {
        LlmUsageSessionAccumulator acc = new LlmUsageSessionAccumulator();
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.DRAFT_BODY, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(15, 25), 1L));
            return null;
        });
        LlmUsageSessionAccumulator.Snapshot snap = acc.snapshot("s1");
        assertEquals(1, snap.callCount());
        assertEquals(15, snap.promptTokens());
        assertEquals(25, snap.completionTokens());
        assertEquals(40, snap.totalTokens());
        assertEquals(1, snap.breakdown().get(305).calls());
        assertEquals(40, snap.breakdown().get(305).totalTokens());
    }

    @Test
    void seedIfAbsentThenAddKeepsPriorTotals() {
        LlmUsageSessionAccumulator acc = new LlmUsageSessionAccumulator();
        Map<Integer, LlmUsageSessionAccumulator.StageAgg> bd = new LinkedHashMap<>();
        bd.put(203, new LlmUsageSessionAccumulator.StageAgg(1, 30));
        acc.seedIfAbsent("s1", new LlmUsageSessionAccumulator.Snapshot(2, 10, 20, 30, bd));
        acc.seedIfAbsent("s1", new LlmUsageSessionAccumulator.Snapshot(99, 0, 0, 0, Map.of()));
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P04, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(5, 5), 1L));
            return null;
        });
        LlmUsageSessionAccumulator.Snapshot snap = acc.snapshot("s1");
        assertEquals(3, snap.callCount());
        assertEquals(15, snap.promptTokens());
        assertEquals(25, snap.completionTokens());
        assertEquals(40, snap.totalTokens());
        assertEquals(1, snap.breakdown().get(203).calls());
        assertEquals(30, snap.breakdown().get(203).totalTokens());
        assertEquals(1, snap.breakdown().get(204).calls());
        assertEquals(10, snap.breakdown().get(204).totalTokens());
    }
}
