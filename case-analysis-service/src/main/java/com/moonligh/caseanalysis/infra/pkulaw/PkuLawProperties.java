package com.moonligh.caseanalysis.infra.pkulaw;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 北大法宝 MCP 配置（法规/案例均优先语义，失败可回落关键词 / Milvus）。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.pkulaw")
public class PkuLawProperties {

    /** 总开关 */
    private boolean enabled = true;

    /** Bearer Token（可含或不含 Bearer 前缀）；默认最新主账号 */
    private String authorization = "";

    /**
     * 第 2 个 Bearer Token；主账号失败并重试 1 次后切换到此账号再重试 1 次。
     * 与 authorization 相同或为空时跳过。
     */
    private String authorizationFallback = "";

    /**
     * 第 3 个 Bearer Token；第 2 个账号失败并重试 1 次后再切换到此账号重试 1 次。
     */
    private String authorizationFallback2 = "";

    /**
     * 调用顺序：默认最新主账号 → 第 2 账号 → 第 3 账号（去重，保留先后）。
     */
    public List<String> authorizationChain() {
        Set<String> ordered = new LinkedHashSet<>();
        addAuth(ordered, authorization);
        addAuth(ordered, authorizationFallback);
        addAuth(ordered, authorizationFallback2);
        return new ArrayList<>(ordered);
    }

    private static void addAuth(Set<String> out, String raw) {
        if (!StringUtils.hasText(raw)) {
            return;
        }
        String v = raw.trim();
        if (!v.regionMatches(true, 0, "Bearer ", 0, 7)) {
            v = "Bearer " + v;
        }
        out.add(v);
    }

    /** 案例检索数据源：self|milvus / mcp|pkulaw / hybrid（见 RetrievalSourceMode、legal-retrieval.yml） */
    private String caseSource = "pkulaw";

    /** 法规检索数据源：与 caseSource 独立配置 */
    private String statuteSource = "pkulaw";

    /** 语义案例检索 MCP 端点 */
    private String caseSemanticUrl = "https://apim-gateway.pkulaw.com/mcp-case-search-service";

    /** 关键词案例检索 MCP 端点 */
    private String caseKeywordUrl = "https://apim-gateway.pkulaw.com/mcp-case";

    /** 语义法规检索 MCP 端点 */
    private String statuteSemanticUrl = "https://apim-gateway.pkulaw.com/mcp-law-search-service";

    /** 关键词法规检索 MCP 端点 */
    private String statuteKeywordUrl = "https://apim-gateway.pkulaw.com/mcp-law";

    /** 语义工具名（以网关 tools/list 为准） */
    private String caseSemanticTool = "search_case";

    /** 语义工具主文本参数名 */
    private String caseSemanticTextField = "text";

    /** 关键词工具名 */
    private String caseKeywordTool = "get_case_list";

    /** 关键词工具全文参数名 */
    private String caseKeywordTextField = "fulltext";

    /** 法规语义工具名 */
    private String statuteSemanticTool = "search_article";

    /** 法规语义主文本参数名 */
    private String statuteSemanticTextField = "text";

    /** 法规关键词工具名 */
    private String statuteKeywordTool = "get_law_list";

    /** 法规关键词全文参数名 */
    private String statuteKeywordTextField = "fulltext";

    /** 精确取条 MCP 端点（get_article） */
    private String statuteExactUrl = "https://apim-gateway.pkulaw.com/mcp-fatiao";

    /** 精确取条工具名 */
    private String statuteExactTool = "get_law_item_content";

    /** 案例召回条数上限 */
    private int caseTopK = 5;

    /** 语义案例命中后最多补全详情的候选数，控制关键词工具调用与积分消耗。 */
    private int caseDetailEnrichMax = 3;

    /** 法规召回条数上限 */
    private int statuteTopK = 5;

    /** 语义法规默认时效过滤（空则不过滤） */
    private String statuteDefaultTimeliness = "现行有效";

    /** 案情明确早于当前年度时，额外补检不限定时效的法规候选。 */
    private boolean historicalStatuteSupplementEnabled = true;

    /** 语义命中后对可解析条号做 get_article 补全文 */
    private boolean exactArticleEnrich = true;

    /** 单次查询最多精确补全文条数 */
    private int exactArticleEnrichMax = 3;

    /** 争议焦点间检索并行度 */
    private int retrieveParallelism = 3;

    /** 同一 query 下法规与案例并行 */
    private boolean statuteCaseParallel = true;

    /** 是否复用短生命周期 MCP session，减少 initialize/close 握手成本。 */
    private boolean sessionReuseEnabled = true;

    /** MCP session 空闲复用窗口；按端点与授权账号隔离。 */
    private int sessionReuseTtlSeconds = 90;

    /** 裁判预测是否按承办法院单独检索样本；无承办法院时不额外检索。 */
    private boolean judgmentSampleRetrievalEnabled = true;

    /** 裁判预测同院样本最多保留条数。 */
    private int judgmentSampleTopK = 10;

    /** 裁判预测样本限定的案件类型；留空则不传。 */
    private String judgmentSampleCaseClassName = "民事一审";

    /** 双路是否额外打 primary+issue combined（默认关，避免同文三打） */
    private boolean dualPathCombinedQuery = false;

    /** 成果层复用争议层命中，避免重复 MCP */
    private boolean reuseDisputeRetrieval = true;

    /** 类案 query 总字符上限 */
    private int caseQueryMaxChars = 1200;

    /** 类案 query 最多事实条数 */
    private int caseQueryMaxFacts = 8;

    /** 类案 query 最多争点条数 */
    private int caseQueryMaxDisputes = 3;

    /** 类案 query 是否附带法院 */
    private boolean caseQueryIncludeCourt = false;

    /** 类案 query 是否附带法官 */
    private boolean caseQueryIncludeJudge = false;

    /** 类案 MCP 命中后重排 */
    private boolean caseRerankEnabled = true;

    /** 同院加分（0=关闭） */
    private double caseRerankCourtBoost = 0.35;

    /** 同法官加分（0=关闭）；叠在同院分之上 */
    private double caseRerankJudgeBoost = 0.5;

    /** TopK 内优先留给同院（含同法官）的名额；0=仅按分数 */
    private int caseSameCourtQuota = 3;

    /** 类案同法官优先最少条数；不足则保留同院 */
    private int caseSameJudgeMin = 2;

    /** 裁判预测同法官优先最少条数；不足回退同院 */
    private int judgmentSameJudgeMin = 3;

    /** 有承办法院时是否额外走 get_case_list(Court) 本院路 */
    private boolean sameCourtCaseRetrievalEnabled = true;

    /** 类案本院路召回条数 */
    private int sameCourtCaseTopK = 5;

    /** 本院路审结日期下限年数；0=不限 */
    private int sameCourtYears = 5;

    /** 案由不同族时剔除类案命中 */
    private boolean caseCauseHardFilter = true;

    /** HTTP 连接超时 ms */
    private int connectTimeoutMs = 8000;

    /** HTTP 读超时 ms */
    private int readTimeoutMs = 45000;

    /** MCP 协议版本 */
    private String protocolVersion = "2024-11-05";

    /** 其它预留端点，便于后续扩展 */
    private Map<String, String> endpoints = new LinkedHashMap<>();
}
