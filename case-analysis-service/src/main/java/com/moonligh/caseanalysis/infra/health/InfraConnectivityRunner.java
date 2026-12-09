package com.moonligh.caseanalysis.infra.health;

import com.moonligh.caseanalysis.infra.minio.MinioConfiguration;
import com.moonligh.caseanalysis.infra.minio.MinioProperties;
import com.moonligh.caseanalysis.infra.vector.StoreInstanceMilvusSettingsLoader;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.CheckHealthResponse;
import io.milvus.param.R;
import io.minio.MinioClient;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动后探测 MySQL / MinIO / Milvus 连通性；失败只打日志，不阻断启动。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class InfraConnectivityRunner implements ApplicationRunner {

    // 数据库
    private final JdbcTemplate jdbcTemplate;
    // MinIO 客户端
    private final MinioClient minioClient;
    // MinIO 配置
    private final MinioProperties minioProperties;
    // Milvus 客户端
    private final MilvusServiceClient milvusServiceClient;
    // Milvus 参数解析
    private final StoreInstanceMilvusSettingsLoader milvusSettingsLoader;

    @Override
    public void run(ApplicationArguments args) {
        // 汇总探测结果
        Map<String, String> result = new LinkedHashMap<>();
        result.put("mysql", probeMysql());
        result.put("minio", probeMinio());
        result.put("milvus", probeMilvus());
        // 打汇总日志
        log.info("基础设施连通性探测完成，result={}", result);
    }

    /**
     * 探测 MySQL。
     */
    private String probeMysql() {
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return Integer.valueOf(1).equals(one) ? "正常" : "异常";
        } catch (Exception e) {
            log.warn("MySQL 连通性探测失败，message={}", e.getMessage());
            return "失败：" + e.getMessage();
        }
    }

    /**
     * 探测 MinIO。
     */
    private String probeMinio() {
        try {
            boolean exists = MinioConfiguration.bucketExists(minioClient, minioProperties.getBucket());
            return exists
                    ? "正常(bucket=" + minioProperties.getBucket() + ")"
                    : "正常(桶不存在，bucket=" + minioProperties.getBucket() + ")";
        } catch (Exception e) {
            log.warn("MinIO 连通性探测失败，message={}", e.getMessage());
            return "失败：" + e.getMessage();
        }
    }

    /**
     * 探测 Milvus。
     */
    private String probeMilvus() {
        try {
            R<CheckHealthResponse> health = milvusServiceClient.checkHealth();
            if (health.getStatus() == R.Status.Success.getCode()) {
                return "正常(" + milvusSettingsLoader.resolve().toSafeMap() + ")";
            }
            return "失败：status=" + health.getStatus() + "，message=" + health.getMessage();
        } catch (Exception e) {
            log.warn("Milvus 连通性探测失败，message={}", e.getMessage());
            return "失败：" + e.getMessage();
        }
    }

}
