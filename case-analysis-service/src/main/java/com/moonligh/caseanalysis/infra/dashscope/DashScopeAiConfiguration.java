package com.moonligh.caseanalysis.infra.dashscope;

import lombok.extern.log4j.Log4j2;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI Alibaba DashScope 接入确认：ChatClient / EmbeddingModel 均由 starter 自动装配。
 */
@Log4j2
@Configuration
public class DashScopeAiConfiguration {

    @Bean
    ApplicationRunner dashScopeAiReadyLogger(ChatClient.Builder chatClientBuilder, EmbeddingModel embeddingModel) {
        return args -> log.info(
                "Spring AI Alibaba DashScope 已就绪：ChatClient.Builder={}, EmbeddingModel={}",
                chatClientBuilder.getClass().getName(),
                embeddingModel.getClass().getName());
    }
}
