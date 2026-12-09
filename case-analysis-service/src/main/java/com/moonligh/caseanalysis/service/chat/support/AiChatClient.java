package com.moonligh.caseanalysis.service.chat.support;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.dashscope.BailianChatFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

/**
 * 业务侧 AI 调用：默认走百炼提供商凭证；指定模型时按提供商协议直连。
 * <p>stage 用于 token 消耗归因，调用方必须显式声明自己属于哪个环节：
 * 本类被文书起草、法律问答等十余处共用，此处无法判定环节，
 * 故不提供无 stage 的便捷重载，漏传即编译不过。</p>
 */
@Component
public class AiChatClient {

    private final BailianChatFactory bailianChatFactory;

    public AiChatClient(BailianChatFactory bailianChatFactory) {
        this.bailianChatFactory = bailianChatFactory;
    }

    /**
     * 流式调用。
     *
     * @param stage        本次调用所属业务环节，决定 token 明细里的环节标签
     * @param systemPrompt 系统提示词，空则不下发
     * @param userMessage  用户消息
     */
    public Flux<ChatResponse> streamResponse(
            LlmCallStageEnum stage, String systemPrompt, String userMessage) {
        ChatClient client = bailianChatFactory.chatClient(stage);
        var prompt = client.prompt();
        if (StringUtils.hasText(systemPrompt)) {
            prompt = prompt.system(systemPrompt);
        }
        return prompt.user(userMessage).stream().chatResponse();
    }

    /**
     * 同步调用。
     *
     * @param stage        本次调用所属业务环节，决定 token 明细里的环节标签
     * @param systemPrompt 系统提示词，空则不下发
     * @param userMessage  用户消息
     */
    public String chat(LlmCallStageEnum stage, String systemPrompt, String userMessage) {
        ChatClient client = bailianChatFactory.chatClient(stage);
        var prompt = client.prompt();
        if (StringUtils.hasText(systemPrompt)) {
            prompt = prompt.system(systemPrompt);
        }
        String content = prompt.user(userMessage).call().content();
        return content == null ? "" : content;
    }
}
