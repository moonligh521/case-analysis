package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * advisor 同步路径单测。
 */
class LlmUsageAdvisorCallTest {

    // 上报方彻底罢工的场景：埋点必须完全兜住，不得渗到业务结果上
    private static final LlmUsageRecorder THROWING_RECORDER = r -> {
        throw new IllegalStateException("recorder down");
    };

    private final List<LlmUsageRecord> recorded = new ArrayList<>();
    private final LlmUsageRecorder recorder = recorded::add;

    private static ChatClientRequest request() {
        return ChatClientRequest.builder().prompt(new Prompt("hi")).build();
    }

    private static ChatClientResponse responseWith(Usage usage) {
        ChatResponse chatResponse = new ChatResponse(
                List.of(new Generation(new AssistantMessage("ok"))),
                ChatResponseMetadata.builder().usage(usage).build());
        return ChatClientResponse.builder().chatResponse(chatResponse).build();
    }

    private LlmUsageAdvisor advisor() {
        return advisorWith(recorder);
    }

    private static LlmUsageAdvisor advisorWith(LlmUsageRecorder recorder) {
        return new LlmUsageAdvisor(
                LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus", recorder);
    }

    // CallAdvisorChain 有 3 个抽象方法（nextCall / getCallAdvisors / copy；继承来的
    // getObservationRegistry 是 default 方法），不是函数式接口，因此不能用 lambda 当桩，
    // 这里 mock 掉下游模型调用这一层边界
    private static CallAdvisorChain chainReturning(ChatClientResponse response) {
        CallAdvisorChain chain = Mockito.mock(CallAdvisorChain.class);
        Mockito.when(chain.nextCall(ArgumentMatchers.any())).thenReturn(response);
        return chain;
    }

    private static CallAdvisorChain chainThrowing(RuntimeException error) {
        CallAdvisorChain chain = Mockito.mock(CallAdvisorChain.class);
        Mockito.when(chain.nextCall(ArgumentMatchers.any())).thenThrow(error);
        return chain;
    }

    // 成功调用记录 token，并原样返回响应
    @Test
    void successfulCallRecordsTokensAndReturnsResponseUntouched() {
        ChatClientResponse expected = responseWith(new DefaultUsage(11, 22));

        ChatClientResponse actual = advisor().adviseCall(request(), chainReturning(expected));

        assertSame(expected, actual);
        assertEquals(1, recorded.size());
        LlmUsageRecord r = recorded.get(0);
        assertEquals(LlmUsageStatusEnum.SUCCESS, r.status());
        assertEquals(LlmCallStageEnum.CA_P03, r.stage());
        assertEquals(LlmCallChannelEnum.TEXT_CHAT, r.channel());
        assertEquals("qwen-plus", r.modelName());
        assertEquals(11, r.promptTokens());
        assertEquals(22, r.completionTokens());
    }

    // EmptyUsage 记为 NO_USAGE，不伪装成零消耗
    @Test
    void emptyUsageIsRecordedAsNoUsage() {
        advisor().adviseCall(request(), chainReturning(responseWith(new EmptyUsage())));

        assertEquals(LlmUsageStatusEnum.NO_USAGE, recorded.get(0).status());
    }

    // 异常必须记为失败且原样抛出：埋点不得改变业务失败行为
    @Test
    void exceptionIsRecordedAsFailedAndRethrown() {
        IllegalStateException boom = new IllegalStateException("model down");

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> advisor().adviseCall(request(), chainThrowing(boom)));

        assertSame(boom, thrown);
        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.FAILED, recorded.get(0).status());
        assertEquals("IllegalStateException", recorded.get(0).errorType());
    }

    // 响应无 metadata 时不应抛异常
    @Test
    void responseWithoutMetadataDoesNotBreakAdvisor() {
        ChatResponse bare = new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        ChatClientResponse resp = ChatClientResponse.builder().chatResponse(bare).build();

        advisor().adviseCall(request(), chainReturning(resp));

        assertEquals(LlmUsageStatusEnum.NO_USAGE, recorded.get(0).status());
    }

    // 耗时必须真实覆盖下游调用：桩链睡 30ms，记录值不应明显小于它
    @Test
    void durationIsRecorded() {
        ChatClientResponse response = responseWith(new DefaultUsage(1, 1));
        CallAdvisorChain slowChain = Mockito.mock(CallAdvisorChain.class);
        Mockito.when(slowChain.nextCall(ArgumentMatchers.any())).thenAnswer(invocation -> {
            Thread.sleep(30);
            return response;
        });

        advisor().adviseCall(request(), slowChain);

        long durationMs = recorded.get(0).durationMs();
        assertTrue(durationMs >= 25, "耗时应覆盖下游调用耗时，实际 " + durationMs + "ms");
    }

    // 上报方抛异常时，成功路径必须原样交还模型已产出的响应实例
    @Test
    void throwingRecorderStillReturnsTheSameResponse() {
        ChatClientResponse expected = responseWith(new DefaultUsage(11, 22));

        ChatClientResponse actual =
                advisorWith(THROWING_RECORDER).adviseCall(request(), chainReturning(expected));

        assertSame(expected, actual);
    }

    // 上报方抛异常时，失败路径必须原样抛出主链产生的那个异常，不得被上报异常顶替
    @Test
    void throwingRecorderStillPropagatesTheOriginalFailure() {
        IllegalStateException modelDown = new IllegalStateException("model down");

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> advisorWith(THROWING_RECORDER).adviseCall(request(), chainThrowing(modelDown)));

        assertSame(modelDown, thrown);
    }

    // 真实 advisor 链回归：getOrder 若与终端 ChatModelCallAdvisor 撞序，
    // 终端 advisor 会先出栈且从不 delegate，本 advisor 一次都不执行、零记录且无任何报错。
    // 直接 mock CallAdvisorChain 的单测覆盖不到这个失效面，所以这里装一条真链。
    @Test
    void advisorRunsInsideRealChatClientChain() {
        ChatResponse modelResponse = new ChatResponse(
                List.of(new Generation(new AssistantMessage("ok"))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(11, 22)).build());
        ChatClient client = ChatClient.builder(new FixedResponseChatModel(modelResponse))
                .defaultAdvisors(advisor())
                .build();

        String content = client.prompt().user("hi").call().content();

        assertEquals("ok", content);
        assertEquals(1, recorded.size(), "真实链上本 advisor 必须被执行且只记一条");
        LlmUsageRecord r = recorded.get(0);
        assertEquals(LlmUsageStatusEnum.SUCCESS, r.status());
        assertEquals(11, r.promptTokens());
        assertEquals(22, r.completionTokens());
    }

    // 固定响应的最小 ChatModel，不出网、不需要 Spring 上下文
    private record FixedResponseChatModel(ChatResponse response) implements ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            return this.response;
        }
    }
}
