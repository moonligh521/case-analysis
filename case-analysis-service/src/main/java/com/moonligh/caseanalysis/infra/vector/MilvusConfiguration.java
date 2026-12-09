package com.moonligh.caseanalysis.infra.vector;

import io.milvus.client.MilvusServiceClient;
import io.milvus.param.ConnectParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Milvus 客户端配置：连接参数优先来自主库 store_instance（亦可 yml）。
 */
@Log4j2
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(VectorProperties.class)
public class MilvusConfiguration {

    // 连接参数解析器
    private final StoreInstanceMilvusSettingsLoader settingsLoader;

    /**
     * 注册 Milvus 客户端；容器销毁时关闭连接。
     */
    @Bean(destroyMethod = "close")
    public MilvusServiceClient milvusServiceClient() {
        // 解析有效连接参数
        StoreInstanceMilvusSettingsLoader.MilvusConnectionSettings settings = settingsLoader.resolve();
        // 组装连接参数
        ConnectParam.Builder builder = ConnectParam.newBuilder()
                .withHost(settings.getHost())
                .withPort(settings.getPort())
                .withDatabaseName(settings.getDatabase());
        // 可选鉴权
        if (StringUtils.hasText(settings.getToken())) {
            builder.withAuthorization(settings.getToken());
        }
        // 创建客户端
        MilvusServiceClient client = new MilvusServiceClient(builder.build());
        // 打就绪日志
        log.info("Milvus 客户端已就绪，source={}, host={}, port={}, database={}",
                settings.getSource(), settings.getHost(), settings.getPort(), settings.getDatabase());
        return client;
    }
}
