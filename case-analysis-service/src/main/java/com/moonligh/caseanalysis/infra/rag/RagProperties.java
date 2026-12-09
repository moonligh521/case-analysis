package com.moonligh.caseanalysis.infra.rag;

import java.util.HashMap;
import java.util.Map;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 只读 RAG 配置：知识库、召回、双路检索（Embedding 统一走 spring.ai.dashscope）。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.rag")
public class RagProperties {

    /** 法规知识库 rag.id；未配则法条检索返回空 */
    private Long statuteKnowledgeId;

    /** 案例知识库 rag.id；未配则案例检索返回空 */
    private Long caseKnowledgeId;

    /** 法条召回条数（单路） */
    private int statuteTopK = 5;

    /** 案例召回条数（单路） */
    private int caseTopK = 3;

    /** 是否启用双路 RAG（案情 + 争议点） */
    private boolean dualPathEnabled = true;

    /** 争议点最大条数 */
    private int maxLegalIssues = 5;

    /** 双路合并后法条上限倍数（相对 statuteTopK） */
    private int statuteMergeMultiplier = 2;

    /** 双路合并后案例上限倍数（相对 caseTopK） */
    private int caseMergeMultiplier = 2;

    /**
     * 可选：覆盖自动生成的 Milvus collection 名。
     * key=ragId，value=collectionName。
     */
    private Map<Long, String> collectionNameOverrides = new HashMap<>();
}
