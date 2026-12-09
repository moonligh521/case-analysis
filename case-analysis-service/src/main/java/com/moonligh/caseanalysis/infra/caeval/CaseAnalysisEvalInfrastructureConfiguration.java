package com.moonligh.caseanalysis.infra.caeval;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.extern.log4j.Log4j2;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.transport.HttpClientTransportOverHTTP;
import org.eclipse.jetty.io.ClientConnector;
import org.eclipse.jetty.util.ssl.SslContextFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JettyClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 旁路评测专用资源：独立线程池 + 独立 DashScope HTTP 连接，避免与主链路争抢。
 */
@Log4j2
@Configuration
@ConditionalOnProperty(prefix = "legal-ai.case-analysis-eval", name = "enabled", havingValue = "true", matchIfMissing = true)
public class CaseAnalysisEvalInfrastructureConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    /**
     * 旁路最多占 2 条 DashScope 连接，主链路保留 LlmHttpClientConfiguration 的 8 条。
     * <p>本 Bean 仅限 {@code @Qualifier("evalHttpClient")} 注入，不得成为主链路唯一 HttpClient。</p>
     */
    private static final int MAX_CONNECTIONS_PER_DESTINATION = 2;
    private static final int MAX_REQUESTS_QUEUED_PER_DESTINATION = 4;

    @Bean(destroyMethod = "shutdown")
    @Qualifier("caseAnalysisEvalExecutor")
    public ExecutorService caseAnalysisEvalExecutor(CaseAnalysisEvalProperties properties) {
        int concurrency = Math.max(1, properties.getAiConcurrency());
        int queueCap = Math.max(8, properties.getAiQueueCapacity());
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                1,
                concurrency,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCap),
                r -> {
                    Thread t = new Thread(r, "caeval");
                    t.setDaemon(true);
                    return t;
                },
                (r, executor) -> log.warn(
                        "旁路评测队列已满，丢弃打分任务 queueCap={} active={}",
                        queueCap,
                        executor.getActiveCount()));
        log.info("旁路评测线程池已启动 concurrency={} queueCap={}", concurrency, queueCap);
        return pool;
    }

    @Bean(name = "evalHttpClient", destroyMethod = "stop")
    public HttpClient evalHttpClient(CaseAnalysisEvalProperties properties) throws Exception {
        Duration readTimeout = Duration.ofSeconds(Math.max(60, properties.getAiReadTimeoutSeconds()));
        SslContextFactory.Client ssl = new SslContextFactory.Client();
        ClientConnector connector = new ClientConnector();
        connector.setSslContextFactory(ssl);
        HttpClient client = new HttpClient(new HttpClientTransportOverHTTP(connector));
        client.setConnectTimeout(CONNECT_TIMEOUT.toMillis());
        client.setIdleTimeout(readTimeout.toMillis());
        client.setAddressResolutionTimeout(CONNECT_TIMEOUT.toMillis());
        client.setMaxConnectionsPerDestination(MAX_CONNECTIONS_PER_DESTINATION);
        client.setMaxRequestsQueuedPerDestination(MAX_REQUESTS_QUEUED_PER_DESTINATION);
        client.start();
        log.info(
                "旁路评测 HttpClient 已启动 readTimeout={}s maxConnPerDest={}",
                readTimeout.toSeconds(),
                MAX_CONNECTIONS_PER_DESTINATION);
        return client;
    }

    @Bean
    @Qualifier("evalRestClientBuilder")
    public RestClient.Builder evalRestClientBuilder(
            @Qualifier("evalHttpClient") HttpClient evalHttpClient, CaseAnalysisEvalProperties properties) {
        Duration readTimeout = Duration.ofSeconds(Math.max(60, properties.getAiReadTimeoutSeconds()));
        JettyClientHttpRequestFactory factory = new JettyClientHttpRequestFactory(evalHttpClient);
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory);
    }
}
