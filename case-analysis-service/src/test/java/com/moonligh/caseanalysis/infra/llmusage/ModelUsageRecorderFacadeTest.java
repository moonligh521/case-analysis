package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.common.model.ModelUsageEvent;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModelUsageRecorderFacadeTest {

    @Test
    void mapsSessionIdAndCaseAnalysisStage() {
        List<LlmUsageRecord> recorded = new ArrayList<>();
        ModelUsageRecorderFacade facade = new ModelUsageRecorderFacade(recorded::add);
        facade.record(new ModelUsageEvent(
                "P08", "TEXT_CHAT", "qwen-plus", "sess-1", "run-9", 10, 4, 14, 20L, "SUCCESS", null));
        LlmUsageRecord row = recorded.get(0);
        assertEquals("sess-1", row.sessionId());
        assertEquals(LlmCallStageEnum.CA_P08, row.stage());
        assertEquals(LlmCallChannelEnum.TEXT_CHAT, row.channel());
        assertEquals(LlmUsageStatusEnum.SUCCESS, row.status());
        assertEquals("qwen-plus", row.modelName());
    }
}
