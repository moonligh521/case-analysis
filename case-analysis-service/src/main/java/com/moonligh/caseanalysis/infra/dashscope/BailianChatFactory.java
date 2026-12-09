package com.moonligh.caseanalysis.infra.dashscope;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.alibaba.cloud.ai.dashscope.common.DashScopeApiConstants;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.dashscope.ModelEndpointResolver.Endpoint;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageAdvisor;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageRecorder;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientAsync;
import com.openai.client.OpenAIClientAsyncImpl;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.credential.BearerTokenCredential;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * Chat：按 {@link Endpoint} 协议构建客户端。
 * 百炼走 compatible-mode + Workspace；OpenAI 兼容协议直连商家。
 * <p>本工厂是全仓库唯一的 {@code ChatClient} 出口，token 采集 advisor 统一在此挂载：
 * 环节由调用方以必填参数声明，漏传即编译不过，覆盖性由编译器保证。</p>
 */
@Component
@RequiredArgsConstructor
public class BailianChatFactory {

    private final DashScopeCredentialCatalog credentialCatalog;
    private final RestClient.Builder restClientBuilder;
    private final LlmUsageRecorder usageRecorder;

    @Value("${spring.ai.dashscope.chat.options.model:qwen-plus}")
    private String defaultModel;

    /**
     * 取默认模型的文本客户端。
     *
     * @param stage 本次调用所属业务环节，决定 token 明细里的环节标签
     */
    public ChatClient chatClient(LlmCallStageEnum stage) {
        return chatClient(stage, defaultModel);
    }

    /**
     * 取指定模型的文本客户端，凭证用当前生效端点。
     *
     * @param stage     本次调用所属业务环节，决定 token 明细里的环节标签
     * @param modelName 模型名，空则回落默认模型
     */
    public ChatClient chatClient(LlmCallStageEnum stage, String modelName) {
        return chatClient(stage, credentialCatalog.currentEndpoint(), modelName);
    }

    /**
     * 取指定端点与模型的文本客户端。
     *
     * @param stage     本次调用所属业务环节，决定 token 明细里的环节标签
     * @param endpoint  凭证与协议来源，空则回落当前生效端点
     * @param modelName 模型名，空则回落默认模型
     */
    public ChatClient chatClient(LlmCallStageEnum stage, Endpoint endpoint, String modelName) {
        return chatClient(stage, endpoint, modelName, restClientBuilder);
    }

    /**
     * 指定 HTTP 客户端构建 Chat（旁路评测等低优先级调用可传入独立 RestClient.Builder）。
     */
    public ChatClient chatClient(
            LlmCallStageEnum stage, Endpoint endpoint, String modelName, RestClient.Builder httpClientBuilder) {
        String model = StringUtils.hasText(modelName) ? modelName.trim() : defaultModel;
        Endpoint ep = endpoint != null ? endpoint : credentialCatalog.currentEndpoint();
        if (!StringUtils.hasText(ep.apiKey())) {
            throw new IllegalStateException("API Key 未配置（提供商默认凭证、模型覆盖或 yml）");
        }
        if (!StringUtils.hasText(ep.chatBaseUrl())) {
            throw new IllegalStateException(ep.dashscope() ? "百炼 compatibleBaseUrl 未配置" : "直连 Base URL 未配置");
        }
        String chatBase = ep.chatBaseUrl();
        if (!chatBase.endsWith("/v1")) {
            chatBase = chatBase + "/v1";
        }
        ClientOptions.Builder clientOptions = new ClientOptions.Builder()
                .httpClient(SpringAiOpenAiHttpClient.builder().build())
                .baseUrl(chatBase)
                .credential(BearerTokenCredential.create(ep.apiKey()));
        if (ep.dashscope() && StringUtils.hasText(ep.workspaceId())) {
            clientOptions.putHeader(DashScopeApiConstants.HEADER_WORK_SPACE_ID, ep.workspaceId());
        }
        ClientOptions options = clientOptions.build();
        OpenAIClient openAiClient = new OpenAIClientImpl(options);
        OpenAIClientAsync openAiClientAsync = new OpenAIClientAsyncImpl(options);
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiClient(openAiClient)
                .openAiClientAsync(openAiClientAsync)
                .options(OpenAiChatOptions.builder().model(model).temperature(0.0).build())
                .build();
        // advisor 逐客户端新建：环节/通道/模型名在构造时定死，复用实例会把明细记到别的环节上。
        // 模型名取自本地变量而非响应 metadata：多模态路径的 metadata 里 model 为空串，不能回读
        return ChatClient.builder(chatModel)
                .defaultAdvisors(
                        new LlmUsageAdvisor(stage, LlmCallChannelEnum.TEXT_CHAT, model, usageRecorder))
                .build();
    }

    /**
     * 取多模态客户端（DashScope 原生协议，供 OCR 与版面预检使用）。
     *
     * @param stage     本次调用所属业务环节，决定 token 明细里的环节标签
     * @param modelName 模型名，空则回落 qwen-vl-plus
     */
    public ChatClient multimodalClient(LlmCallStageEnum stage, String modelName) {
        String model = StringUtils.hasText(modelName) ? modelName.trim() : "qwen-vl-plus";
        DashScopeCredentialCatalog.Cred cred = credentialCatalog.current();
        if (!StringUtils.hasText(cred.apiKey())) {
            throw new IllegalStateException("百炼 API Key 未配置");
        }
        DashScopeApi.Builder apiBuilder = DashScopeApi.builder().apiKey(cred.apiKey());
        if (StringUtils.hasText(cred.baseUrl())) {
            apiBuilder.baseUrl(cred.baseUrl());
        }
        if (StringUtils.hasText(cred.workspaceId())) {
            apiBuilder.workSpaceId(cred.workspaceId());
        }
        DashScopeChatModel chatModel = DashScopeChatModel.builder()
                .dashScopeApi(apiBuilder.build())
                .defaultOptions(DashScopeChatOptions.builder().model(model).temperature(0.0).multiModel(true).build())
                .build();
        return ChatClient.builder(chatModel)
                .defaultAdvisors(
                        new LlmUsageAdvisor(stage, LlmCallChannelEnum.MULTIMODAL, model, usageRecorder))
                .build();
    }
}
