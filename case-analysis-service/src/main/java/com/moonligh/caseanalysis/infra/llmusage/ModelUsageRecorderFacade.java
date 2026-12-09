package com.moonligh.caseanalysis.infra.llmusage;

import com.moonligh.caseanalysis.common.model.ModelUsageEvent;
import com.moonligh.caseanalysis.common.model.ModelUsageRecorder;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 将公共用量事件转发到现有 JDBC 记录器，保持 sessionId 归因不变。
 */
@Component
@RequiredArgsConstructor
public class ModelUsageRecorderFacade implements ModelUsageRecorder {

    private final LlmUsageRecorder recorder;

    @Override
    public void record(ModelUsageEvent event) {
        if (event == null) {
            return;
        }
        recorder.record(new LlmUsageRecord(
                LlmCallStageEnum.ofCaseAnalysisNode(event.stage()),
                channel(event.channel()),
                event.model(),
                event.sessionId(),
                null,
                event.promptTokens(),
                event.completionTokens(),
                event.totalTokens(),
                event.durationMs(),
                status(event.status()),
                event.errorType()));
    }

    private static LlmCallChannelEnum channel(String raw) {
        if ("MULTIMODAL".equalsIgnoreCase(raw)) {
            return LlmCallChannelEnum.MULTIMODAL;
        }
        if ("EMBEDDING".equalsIgnoreCase(raw)) {
            return LlmCallChannelEnum.EMBEDDING;
        }
        return LlmCallChannelEnum.TEXT_CHAT;
    }

    private static LlmUsageStatusEnum status(String raw) {
        if ("FAILED".equalsIgnoreCase(raw)) {
            return LlmUsageStatusEnum.FAILED;
        }
        if ("NO_USAGE".equalsIgnoreCase(raw)) {
            return LlmUsageStatusEnum.NO_USAGE;
        }
        return LlmUsageStatusEnum.SUCCESS;
    }
}
