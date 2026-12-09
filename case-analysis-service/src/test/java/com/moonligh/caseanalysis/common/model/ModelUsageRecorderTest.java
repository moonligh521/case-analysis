package com.moonligh.caseanalysis.common.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModelUsageRecorderTest {

    @Test
    void recordsSessionAndRunId() {
        List<ModelUsageEvent> events = new ArrayList<>();
        ModelUsageRecorder recorder = events::add;
        recorder.record(new ModelUsageEvent(
                "P08", "TEXT_CHAT", "qwen-plus", "sess-1", "run-9", 10, 4, 14, 20L, "SUCCESS", null));
        assertEquals(1, events.size());
        assertEquals("sess-1", events.get(0).sessionId());
        assertEquals("run-9", events.get(0).runId());
        assertEquals("P08", events.get(0).stage());
    }
}
