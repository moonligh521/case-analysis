package com.moonligh.caseanalysis.service.caseanalysis.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseCatalog;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseEntry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 案由库条件检索工具：供案情梳理 Agent 调用，禁止脱离案由库编造案由。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class CaseCauseTools {

    private final ObjectProvider<CaseCauseCatalog> catalogProvider;
    private final ObjectMapper objectMapper;

    @Tool(description = """
            按条件检索官方案由库（现行民事案由），不全量返回。
            必须先调用本工具再填写 causeOfAction；causeOfAction/causeCode 只能选自返回结果。
            关键词必须尽量具体（如「分期付款」「民间借贷」），禁止只用过粗词后随便点选同级兄弟案由。
            有更细叶子且与案情特征词匹配时，必须选叶子而非父案由。
            可先粗查再按 parentCode 下钻；也可传 factContext 辅助排序。
            """)
    public String searchCaseCauses(
            @ToolParam(description = "关键词，优先用案情特征词：分期付款、凭样品、民间借贷、房屋买卖等") String keyword,
            @ToolParam(description = "可选：层级 3 或 4；不传则三级及以上都可") Integer levelNo,
            @ToolParam(description = "可选：父案由 code，用于下钻") String parentCode,
            @ToolParam(description = "可选：true 时只返回叶子案由；有细分特征时建议 true") Boolean leafOnly,
            @ToolParam(description = "可选：案情摘要/事实原文，用于把更匹配的案由排前面") String factContext,
            @ToolParam(description = "返回条数，默认 10，最大 20") Integer limit) {
        long t0 = System.currentTimeMillis();
        CaseAnalysisInvocationLog.thirdPartyStart(
                "案由库检索",
                "keyword=" + keyword + " parentCode=" + parentCode + " leafOnly=" + leafOnly);
        CaseCauseCatalog catalog = catalogProvider.getIfAvailable();
        Map<String, Object> body = new LinkedHashMap<>();
        if (catalog == null) {
            body.put("ok", false);
            body.put("message", "案由库未启用");
            body.put("items", List.of());
            return write(body);
        }
        if (!StringUtils.hasText(keyword) && !StringUtils.hasText(parentCode)) {
            body.put("ok", false);
            body.put("message", "必须提供 keyword 或 parentCode");
            body.put("items", List.of());
            body.put("hint", "请从案情提取特征词再查，例如：分期付款、买卖、民间借贷");
            return write(body);
        }
        int lim = limit == null ? 10 : limit;
        List<CaseCauseEntry> hits =
                catalog.search(keyword, levelNo, parentCode, leafOnly, lim, factContext);
        List<Map<String, Object>> items = new ArrayList<>();
        for (CaseCauseEntry e : hits) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.id());
            m.put("code", e.code());
            m.put("name", e.name());
            m.put("fullPath", e.fullPath());
            m.put("levelNo", e.levelNo());
            m.put("leaf", e.leaf());
            items.add(m);
        }
        body.put("ok", true);
        body.put("count", items.size());
        body.put("items", items);
        if (items.isEmpty()) {
            body.put("hint", "无命中：换更短或更具体的特征词，或去掉 levelNo/leafOnly 再查");
        } else {
            body.put(
                    "hint",
                    "优先选与事实特征词最吻合的叶子案由；禁止选事实中未出现特征的兄弟案由（如无样品却选凭样品）");
        }
        String json = write(body);
        CaseAnalysisInvocationLog.thirdPartyComplete(
                "案由库检索",
                System.currentTimeMillis() - t0,
                "count=" + items.size() + " preview=" + CaseAnalysisInvocationLog.preview(json));
        return json;
    }

    private String write(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            log.warn("案由检索结果序列化失败: {}", e.getMessage());
            return "{\"ok\":false,\"items\":[]}";
        }
    }
}
