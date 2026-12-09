package com.moonligh.caseanalysis.infra.vector;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 向量库配置：优先从 MySQL store_instance 加载，yml 作兜底。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.vector")
public class VectorProperties {

    /**
     * 配置来源：store-instance=读库表；yml=仅用下方 milvus 兜底。
     */
    private String source = "store-instance";

    /**
     * store_instance.type：与 snail-ai 中 MILVUS=2 对齐。
     */
    private Integer storeInstanceType = 2;

    /** yml 兜底的 Milvus 连接 */
    private Milvus milvus = new Milvus();

    /**
     * Milvus 连接兜底项。
     */
    @Data
    public static class Milvus {

        /** 主机 */
        private String host = "localhost";

        /** 端口 */
        private int port = 19530;

        /** 数据库名 */
        private String database = "default";

        /** 可选鉴权（token，或 username:password） */
        private String token;

        /** 集合名前缀 */
        private String collectionPrefix = "snail_rag_vector";
    }
}
