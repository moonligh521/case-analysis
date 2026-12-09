package com.moonligh.caseanalysis.service.caseanalysis.project;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeElaborateInputView;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeInputView;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSourceKind;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import com.moonligh.caseanalysis.infra.rag.RetrievalBudget;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeOutputGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeQualityGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPlanConsistencyGate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 阶段投影：把 NormalizedOrganize 裁成 P04/P05 视图，禁止把原始梳理 JSON 整包下传。
 */
@Component
public class CaseAnalysisStageProjector {

    /** 每个焦点最多带入的相关事实要点条数。 */
    static final int RELATED_FACTS = 8;

    /** 每个焦点最多带入的相关请求条数。 */
    static final int RELATED_CLAIMS = 4;

    /** 检索命中正文（法条原文/案例要旨）硬截断长度。 */
    static final int RETRIEVAL_TEXT = 200;

    /**
     * 投影 P04 入参：编号短句 + 输出规则，不含原始长 facts。
     */
    public DisputeInputView projectDisputeInput(NormalizedOrganize n) {
        /** 空整理仍返回带规则的空视图，避免下游判空。 */
        if (n == null) {
            n = new NormalizedOrganize();
        }
        /** 视图与用户可见 organize 分离。 */
        DisputeInputView v = new DisputeInputView();
        /** 案由名称供模型写检索问法。 */
        v.setCauseName(n.getCauseName());
        /** 案由编码原样带出。 */
        v.setCauseCode(n.getCauseCode());
        /** 当事人拆成三组名单，避免再传整份梳理对象。 */
        Map<String, List<String>> parties = new LinkedHashMap<>();
        parties.put("plaintiffs", copyNames(n.getPlaintiffs()));
        parties.put("defendants", copyNames(n.getDefendants()));
        parties.put("thirdParties", copyNames(n.getThirdParties()));
        v.setParties(parties);
        /** 事实要点格式化为「F01 文本」。 */
        v.setFactBullets(formatFacts(n.getFactBullets()));
        /** 请求要点格式化为「C01 文本」。 */
        v.setClaimBullets(formatClaims(n.getClaimBullets()));
        /** 冲突转成可读短句，禁止静默丢矛盾。 */
        v.setConflicts(formatConflicts(n.getConflicts()));
        /** 把硬限制写进规则，提示模型并与 Guard 对齐。 */
        v.setRules(p04Rules());
        return v;
    }

    /**
     * 投影 P05 入参 JSON：每个焦点只带相关要点与裁剪后的检索命中。
     */
    public String projectDisputeElaborateJson(
            NormalizedOrganize n,
            List<CaseDisputeItem> disputes,
            List<Map<String, Object>> retrievalByDispute,
            ObjectMapper mapper) {
        return projectDisputeElaborateJson(n, disputes, retrievalByDispute, mapper, null);
    }

    public String projectDisputeElaborateJson(
            NormalizedOrganize n,
            List<CaseDisputeItem> disputes,
            List<Map<String, Object>> retrievalByDispute,
            ObjectMapper mapper,
            CaseOrganizeSnapshot organize) {
        /** 空整理按空要点处理。 */
        if (n == null) {
            n = new NormalizedOrganize();
        }
        /** P05 包装对象：焦点切片列表 + 阐述字数规则。 */
        DisputeElaborateInputView view = new DisputeElaborateInputView();
        /** 规则与 Guard 的 ELAB_P05 保持一致。 */
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("elaborationMaxChars", DisputeOutputGuard.ELAB_P05);
        view.setRules(rules);
        /** 按焦点组装瘦身 map。 */
        view.setDisputes(buildDisputeMaps(n, disputes, retrievalByDispute));
        try {
            ObjectNode root = mapper.createObjectNode();
            root.set("paymentLedgerSummary", mapper.valueToTree(PaymentPlanConsistencyGate.ledgerSummary(organize)));
            ObjectNode viewNode = mapper.valueToTree(view);
            viewNode.fields().forEachRemaining(entry -> root.set(entry.getKey(), entry.getValue()));
            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            /** 序列化失败视为阶段错误，由调用方转成业务异常。 */
            throw new IllegalStateException("争议阐述入参序列化失败：" + e.getMessage(), e);
        }
    }

    /**
     * P04 规则：条数上限与各短字段字数、阐述必须为空。
     */
    private static Map<String, Object> p04Rules() {
        /** 用有序 map，序列化字段顺序稳定。 */
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("maxDisputes", DisputeOutputGuard.MAX_DISPUTES);
        rules.put("minDisputes", DisputeQualityGate.MIN_DISPUTES);
        rules.put("forbidBroadTitles", Boolean.TRUE);
        rules.put("factBasisMaxChars", DisputeOutputGuard.FACT);
        rules.put("retrievalQueryMaxChars", DisputeOutputGuard.QUERY);
        rules.put("titleMaxChars", DisputeOutputGuard.TITLE);
        rules.put("elaborationMustBeEmpty", Boolean.TRUE);
        return rules;
    }

    /**
     * 复制名单，空入参得到空列表。
     */
    private static List<String> copyNames(List<String> names) {
        /** 避免与整理结果共享可变列表。 */
        if (names == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(names);
    }

    /**
     * 事实要点格式化为编号短句。
     */
    private static List<String> formatFacts(List<FactBullet> bullets) {
        /** 空列表保持空，不编造要点。 */
        if (bullets == null) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (FactBullet b : bullets) {
            /** 跳过空槽。 */
            if (b == null) {
                continue;
            }
            out.add(formatLine(b.getId(), withSourceLabel(b)));
        }
        return out;
    }

    private static String withSourceLabel(FactBullet b) {
        EvidenceSourceKind kind = EvidenceSourceKind.fromCodeOrLabel(b.getSourceType());
        if (kind == null) {
            kind = EvidenceSourceKind.AI_ANALYSIS;
        }
        String body = b.getText() == null ? "" : b.getText().trim();
        return "[" + kind.label() + "] " + body;
    }

    /**
     * 请求要点格式化为编号短句。
     */
    private static List<String> formatClaims(List<ClaimBullet> bullets) {
        /** 空列表保持空。 */
        if (bullets == null) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (ClaimBullet b : bullets) {
            /** 跳过空槽。 */
            if (b == null) {
                continue;
            }
            out.add(formatLine(b.getId(), b.getText()));
        }
        return out;
    }

    /**
     * 拼成「编号 + 空格 + 文本」。
     */
    private static String formatLine(String id, String text) {
        /** 编号缺省时只出文本，避免出现 "null xxx"。 */
        String prefix = id == null ? "" : id;
        String body = text == null ? "" : text;
        /** 两者都有时用空格连接，与 P04 单测约定一致。 */
        if (prefix.isEmpty()) {
            return body;
        }
        if (body.isEmpty()) {
            return prefix;
        }
        return prefix + " " + body;
    }

    /**
     * 把结构化冲突转成可读短句。
     */
    private static List<String> formatConflicts(List<Map<String, Object>> conflicts) {
        /** 无冲突则给空列表。 */
        if (conflicts == null) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (Map<String, Object> c : conflicts) {
            /** 跳过空槽。 */
            if (c == null) {
                continue;
            }
            out.add(formatConflict(c));
        }
        return out;
    }

    /**
     * 单条冲突：主题 + 编号列表。
     */
    private static String formatConflict(Map<String, Object> c) {
        /** 缺主题时用兜底文案，仍保留编号以便回溯。 */
        Object topicObj = c.get("topic");
        String topic = topicObj == null || String.valueOf(topicObj).isBlank()
                ? "冲突要点"
                : String.valueOf(topicObj);
        /** 编号列表用 / 拼接，对齐设计示例。 */
        Object ids = c.get("bulletIds");
        String joined;
        if (ids instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object id : list) {
                if (id != null) {
                    parts.add(String.valueOf(id));
                }
            }
            joined = String.join("/", parts);
        } else {
            joined = ids == null ? "" : String.valueOf(ids);
        }
        if (!StringUtils.hasText(joined)) {
            return topic;
        }
        return topic + "存在两种说法：" + joined;
    }

    /**
     * 按焦点组装 P05 瘦身 map：短字段 + 相关要点 + 裁剪检索。
     */
    private static List<Map<String, Object>> buildDisputeMaps(
            NormalizedOrganize n,
            List<CaseDisputeItem> disputes,
            List<Map<String, Object>> retrievalByDispute) {
        /** 无焦点则空列表。 */
        if (disputes == null) {
            return new ArrayList<>();
        }
        /** 检索行按焦点 id 索引，便于对齐。 */
        Map<String, Map<String, Object>> retrievalById = indexRetrieval(retrievalByDispute);
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < disputes.size(); i++) {
            CaseDisputeItem d = disputes.get(i);
            /** 跳过空槽。 */
            if (d == null) {
                continue;
            }
            /** 从标题与事实依据抽取二元语法，做简单关键词重叠。 */
            Set<String> keys = keywords(d.getTitle(), d.getFactBasis());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", d.getId());
            row.put("title", d.getTitle());
            row.put("factBasis", d.getFactBasis());
            row.put("retrievalQuery", d.getRetrievalQuery());
            /** 相关事实最多 8 条。 */
            row.put("relatedFactBullets", pickFacts(n.getFactBullets(), keys, RELATED_FACTS));
            /** 相关请求最多 4 条。 */
            row.put("relatedClaims", pickClaims(n.getClaimBullets(), keys, RELATED_CLAIMS));
            /** 先按 id 取检索，缺 id 再按下标回退。 */
            Map<String, Object> retrievalRow = null;
            if (d.getId() != null) {
                retrievalRow = retrievalById.get(d.getId());
            }
            if (retrievalRow == null && retrievalByDispute != null && i < retrievalByDispute.size()) {
                retrievalRow = retrievalByDispute.get(i);
            }
            Object hits = retrievalRow == null ? null : retrievalRow.get("hits");
            row.put("retrievalHits", slimHits(hits));
            out.add(row);
        }
        return out;
    }

    /**
     * 把检索行按 id 建索引。
     */
    private static Map<String, Map<String, Object>> indexRetrieval(List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        if (rows == null) {
            return byId;
        }
        for (Map<String, Object> row : rows) {
            if (row == null || row.get("id") == null) {
                continue;
            }
            byId.put(String.valueOf(row.get("id")), row);
        }
        return byId;
    }

    /**
     * 从标题/依据抽出连续二字词，供重叠打分。
     */
    private static Set<String> keywords(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null) {
                sb.append(p);
            }
        }
        /** 去掉空白与标点后再切二元组，适配无空格的中文。 */
        String compact = sb.toString().replaceAll("[\\s\\p{Punct}，。；：、！？]+", "");
        Set<String> grams = new LinkedHashSet<>();
        for (int i = 0; i + 2 <= compact.length(); i++) {
            grams.add(compact.substring(i, i + 2));
        }
        return grams;
    }

    /**
     * 按关键词重叠挑相关事实，分数为 0 的丢掉。
     */
    private static List<String> pickFacts(List<FactBullet> bullets, Set<String> keys, int max) {
        if (bullets == null || keys.isEmpty()) {
            return new ArrayList<>();
        }
        List<int[]> scored = new ArrayList<>();
        for (int i = 0; i < bullets.size(); i++) {
            FactBullet b = bullets.get(i);
            if (b == null) {
                continue;
            }
            int s = overlapScore(b.getText(), keys);
            if (s > 0) {
                scored.add(new int[] {i, s});
            }
        }
        scored.sort((a, b) -> {
            int cmp = Integer.compare(b[1], a[1]);
            return cmp != 0 ? cmp : Integer.compare(a[0], b[0]);
        });
        List<String> out = new ArrayList<>();
        for (int[] pair : scored) {
            if (out.size() >= max) {
                break;
            }
            FactBullet b = bullets.get(pair[0]);
            out.add(formatLine(b.getId(), withSourceLabel(b)));
        }
        return out;
    }

    /**
     * 按关键词重叠挑相关请求。
     */
    private static List<String> pickClaims(List<ClaimBullet> bullets, Set<String> keys, int max) {
        if (bullets == null || keys.isEmpty()) {
            return new ArrayList<>();
        }
        List<int[]> scored = new ArrayList<>();
        for (int i = 0; i < bullets.size(); i++) {
            ClaimBullet b = bullets.get(i);
            if (b == null) {
                continue;
            }
            int s = overlapScore(b.getText(), keys);
            if (s > 0) {
                scored.add(new int[] {i, s});
            }
        }
        scored.sort((a, b) -> {
            int cmp = Integer.compare(b[1], a[1]);
            return cmp != 0 ? cmp : Integer.compare(a[0], b[0]);
        });
        List<String> out = new ArrayList<>();
        for (int[] pair : scored) {
            if (out.size() >= max) {
                break;
            }
            ClaimBullet b = bullets.get(pair[0]);
            out.add(formatLine(b.getId(), b.getText()));
        }
        return out;
    }

    /**
     * 统计文本中命中的二字词个数。
     */
    private static int overlapScore(String text, Set<String> keys) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int s = 0;
        for (String k : keys) {
            if (text.contains(k)) {
                s++;
            }
        }
        return s;
    }

    /**
     * 裁剪检索命中：法条留名称+条号+摘要，案例留案号+要旨，正文 ≤200 字。
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> slimHits(Object hits) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Object> statutes = List.of();
        List<Object> cases = List.of();
        if (hits instanceof Map<?, ?> map) {
            Object s = map.get("statutes");
            if (s instanceof List<?> list) {
                statutes = (List<Object>) list;
            }
            Object c = map.get("cases");
            if (c instanceof List<?> list) {
                cases = (List<Object>) list;
            }
        }
        out.put("statutes", slimStatutes(statutes));
        out.put("cases", slimCases(cases));
        return out;
    }

    /**
     * 法条瘦身：名称、条号、正文截断。
     */
    private static List<Map<String, Object>> slimStatutes(List<Object> items) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (items == null) {
            return out;
        }
        for (Object item : items) {
            if (item == null) {
                continue;
            }
            Map<String, Object> slim = new LinkedHashMap<>();
            slim.put("name", field(item, "name"));
            slim.put("articleNo", field(item, "articleNo"));
            String content = field(item, "content");
            if (content == null) {
                content = field(item, "summary");
            }
            slim.put("content", DisputeOutputGuard.truncate(content, RETRIEVAL_TEXT));
            out.add(slim);
            if (out.size() >= RetrievalBudget.DISPUTE_STATUTE_KEEP) {
                break;
            }
        }
        return out;
    }

    /**
     * 案例瘦身：案号、标题、要旨截断。
     */
    private static List<Map<String, Object>> slimCases(List<Object> items) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (items == null) {
            return out;
        }
        for (Object item : items) {
            if (item == null) {
                continue;
            }
            Map<String, Object> slim = new LinkedHashMap<>();
            slim.put("caseNo", field(item, "caseNo"));
            slim.put("title", field(item, "title"));
            String summary = field(item, "summary");
            if (summary == null) {
                summary = field(item, "content");
            }
            slim.put("summary", DisputeOutputGuard.truncate(summary, RETRIEVAL_TEXT));
            out.add(slim);
            if (out.size() >= RetrievalBudget.DISPUTE_CASE_KEEP) {
                break;
            }
        }
        return out;
    }

    /**
     * 从 map 命中项取字符串字段；缺省返回 null。
     */
    private static String field(Object item, String key) {
        if (!(item instanceof Map<?, ?> map)) {
            return null;
        }
        Object v = map.get(key);
        return v == null ? null : String.valueOf(v);
    }
}
