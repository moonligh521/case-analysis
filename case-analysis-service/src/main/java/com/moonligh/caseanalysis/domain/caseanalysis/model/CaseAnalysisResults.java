package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 五类分析成果快照（结构化，对齐前端）。
 */
@Data
public class CaseAnalysisResults {

    /** 法律适用 */
    private LawApplyBlock lawApply = new LawApplyBlock();

    /** 法律意见 */
    private OpinionBlock opinion = new OpinionBlock();

    /** 证据清单 */
    private EvidenceBlock evidence = new EvidenceBlock();

    /** 裁判预测（占位） */
    private JudgmentBlock judgment = new JudgmentBlock();

    /** 延展分析（占位） */
    private ExtendBlock extend = new ExtendBlock();

    /** 法律适用块 */
    @Data
    public static class LawApplyBlock {
        /** 法规列表（Map 宽松兼容模型输出） */
        private List<Map<String, Object>> statutes = new ArrayList<>();
        /** 案例列表 */
        private List<Map<String, Object>> cases = new ArrayList<>();
        /** 空结果提示 */
        private String emptyHint;
        /** 本成果实际引用的 ToolEvidence.sourceId；只能取自本轮 evidenceIndex。 */
        private List<String> sourceIds = new ArrayList<>();
        private String sessionId;
        private String issueRevision;
        private List<String> issueIds = new ArrayList<>();
        private List<String> canonicalIds = new ArrayList<>();
        private List<SourceRef> sourceRefs = new ArrayList<>();
    }

    /** 法律意见块 */
    @Data
    public static class OpinionBlock {
        /** 标题 */
        private String title;
        /** 章节 */
        private List<Map<String, Object>> sections = new ArrayList<>();
        private List<String> sourceIds = new ArrayList<>();
        private String sessionId;
        private String issueRevision;
        private List<String> issueIds = new ArrayList<>();
        private List<String> canonicalIds = new ArrayList<>();
        private List<SourceRef> sourceRefs = new ArrayList<>();
    }

    /** 证据清单块 */
    @Data
    public static class EvidenceBlock {
        /** 已有证据 */
        private List<Map<String, Object>> existing = new ArrayList<>();
        /** 待收集 */
        private List<Map<String, Object>> toCollect = new ArrayList<>();
        /** 与 existing 列表同源；禁止模型自行填写。 */
        private Integer existingCount;
        /** 与 toCollect 列表同源；禁止模型自行填写。 */
        private Integer toCollectCount;
        private List<String> sourceIds = new ArrayList<>();
        private List<EvidenceMatrixRow> matrix = new ArrayList<>();
        private String sessionId;
        private String issueRevision;
        private List<String> issueIds = new ArrayList<>();
        private List<String> canonicalIds = new ArrayList<>();
        private List<SourceRef> sourceRefs = new ArrayList<>();
    }

    /** 裁判预测块 */
    @Data
    public static class JudgmentBlock {
        /** 说明：有类案为参考声明，无类案为「暂无数据」 */
        private String note = "暂无数据";
        /** 支持因素（禁止胜诉概率） */
        private List<String> supportingFactors = new ArrayList<>();
        /** 不利因素 */
        private List<String> unfavorableFactors = new ArrayList<>();
        /** 每个争点的四态结论与条件/请求风险范围，不将 CONDITIONAL 混入不利因素。 */
        private List<Map<String, Object>> conclusionScopes = new ArrayList<>();
        /** 类案列表 */
        private List<Map<String, Object>> similarCases = new ArrayList<>();
        /** 样本数量（律师 5.2） */
        private Integer sampleCount;
        /** 样本范围：地域/审级/时间等摘要 */
        private String sampleScope;
        /** 筛选口径 */
        private String filterCriteria;
        /** 数据缺口说明 */
        private String dataGaps;
        private List<String> sourceIds = new ArrayList<>();
        private String sessionId;
        private String issueRevision;
        private List<String> issueIds = new ArrayList<>();
        private List<String> canonicalIds = new ArrayList<>();
        private List<SourceRef> sourceRefs = new ArrayList<>();
    }

    /** 统一 AI 免责声明（律师 6.3） */
    public static final String AI_DISCLAIMER =
            "本结果由AI辅助生成，仅供参考，不构成法律意见或胜诉承诺。";

    /** 延展分析块 */
    @Data
    public static class ExtendBlock {
        /** 问题+解答（PRD 延展分析） */
        private List<Map<String, Object>> items = new ArrayList<>();
        /** 兼容旧 Prompt 只出问题列表 */
        private List<String> questions = new ArrayList<>();
        private List<String> sourceIds = new ArrayList<>();
        private String sessionId;
        private String issueRevision;
        private List<String> issueIds = new ArrayList<>();
        private List<String> canonicalIds = new ArrayList<>();
        private List<SourceRef> sourceRefs = new ArrayList<>();
    }
}
