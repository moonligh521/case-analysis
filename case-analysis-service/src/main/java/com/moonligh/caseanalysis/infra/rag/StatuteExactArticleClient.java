package com.moonligh.caseanalysis.infra.rag;

import java.util.Optional;

/**
 * 按法名 + 条号精确取条文（MCP get_article 等），失败由调用方回落 legal_rag_chunk。
 */
public interface StatuteExactArticleClient {

    /**
     * @param lawName   法规标题
     * @param articleNo 条号（阿拉伯或中文均可）
     * @return 命中条文；未命中或服务关闭时 empty
     */
    Optional<StatuteArticleLookup.StatuteHit> findExact(String lawName, String articleNo);
}
