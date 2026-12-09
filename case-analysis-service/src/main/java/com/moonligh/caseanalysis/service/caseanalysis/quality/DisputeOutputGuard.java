package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/**
 * 争议焦点输出硬校验：按阶段截断字段、清空或限制阐述，条数最多 6 且不足 3 不补造。
 */
@Log4j2
public final class DisputeOutputGuard {

    /** 焦点标题最长字数。 */
    public static final int TITLE = 30;

    /** 事实依据最长字数。 */
    public static final int FACT = 80;

    /** 检索问法最长字数。 */
    public static final int QUERY = 60;

    /** P05 阐述最长字数。 */
    public static final int ELAB_P05 = 800;

    /** 争议条数上限；多于该值只保留前若干条。 */
    public static final int MAX_DISPUTES = 6;

    /** 工具类禁止实例化。 */
    private DisputeOutputGuard() {
    }

    /**
     * P04 输出守卫：截断短字段、强制 elaboration 为空、最多保留 6 条。
     */
    public static List<CaseDisputeItem> guardP04(List<CaseDisputeItem> in) {
        /** P04 必须清空阐述，避免模型把长文写进候选 JSON。 */
        return guard(in, true);
    }

    /**
     * P05 输出守卫：同样截断短字段，阐述上限 800 字，最多保留 6 条。
     */
    public static List<CaseDisputeItem> guardP05(List<CaseDisputeItem> in) {
        /** P05 保留阐述但硬截断，防止再次撑爆 JSON。 */
        return guard(in, false);
    }

    /**
     * 统一拷贝并截断；不修改入参列表与其中对象。
     */
    private static List<CaseDisputeItem> guard(List<CaseDisputeItem> in, boolean clearElaboration) {
        /** 空入参视为没有焦点，返回空列表而不是 null。 */
        if (in == null) {
            return new ArrayList<>();
        }
        /** 产出新列表，避免调用方共享可变对象。 */
        List<CaseDisputeItem> out = new ArrayList<>();
        /** 按原顺序扫描，超过上限即停。 */
        for (CaseDisputeItem item : in) {
            /** 已满 6 条则丢弃后续，不补造也不重排。 */
            if (out.size() >= MAX_DISPUTES) {
                break;
            }
            /** 空槽跳过，避免 NPE。 */
            if (item == null) {
                continue;
            }
            /** 写入截断后的副本。 */
            out.add(copyGuarded(item, clearElaboration));
        }
        return out;
    }

    /**
     * 按 Unicode 码点长度硬截断（BMP 汉字下 String.length 即可）。
     */
    public static String truncate(String s, int max) {
        /** 空值按空串处理，保证调用方总能拿到非 null 字段。 */
        if (s == null) {
            return "";
        }
        /** 未超限原样返回。 */
        if (s.length() <= max) {
            return s;
        }
        /** 超限直接切前 max 个码元，不做省略号。 */
        return s.substring(0, max);
    }

    /**
     * 复制一条焦点并按阶段规则截断字段。
     */
    private static CaseDisputeItem copyGuarded(CaseDisputeItem src, boolean clearElaboration) {
        /** 新对象承接截断结果，入参保持不变。 */
        CaseDisputeItem d = new CaseDisputeItem();
        /** 标识原样保留，便于 P04/P05 按 id 对齐。 */
        d.setId(src.getId());
        d.setCanonicalIssueId(src.getCanonicalIssueId());
        d.setIssueCode(src.getIssueCode());
        d.setDisputeType(src.getDisputeType());
        d.setPriority(src.getPriority());
        d.setFactIds(new ArrayList<>(src.getFactIds() == null ? List.of() : src.getFactIds()));
        d.setPaymentPhaseNos(new ArrayList<>(
                src.getPaymentPhaseNos() == null ? List.of() : src.getPaymentPhaseNos()));
        d.setOpenConditions(new ArrayList<>(
                src.getOpenConditions() == null ? List.of() : src.getOpenConditions()));
        d.setAuthorityRefs(new ArrayList<>(
                src.getAuthorityRefs() == null ? List.of() : src.getAuthorityRefs()));
        d.setCounterAuthorityRefs(new ArrayList<>(
                src.getCounterAuthorityRefs() == null ? List.of() : src.getCounterAuthorityRefs()));
        d.setCanonicalOperation(src.getCanonicalOperation());
        d.setMergeSourceCanonicalIssueIds(new ArrayList<>(
                src.getMergeSourceCanonicalIssueIds() == null ? List.of() : src.getMergeSourceCanonicalIssueIds()));
        d.setConclusionType(src.getConclusionType());
        d.setConclusionConditions(new ArrayList<>(
                src.getConclusionConditions() == null ? List.of() : src.getConclusionConditions()));
        d.setConclusionNextActions(new ArrayList<>(
                src.getConclusionNextActions() == null ? List.of() : src.getConclusionNextActions()));
        d.setPartyArguments(new java.util.LinkedHashMap<>(
                src.getPartyArguments() == null ? java.util.Map.of() : src.getPartyArguments()));
        d.setDescriptionStatus(src.getDescriptionStatus());
        d.setDescriptionMessage(src.getDescriptionMessage());
        d.setActiveRunId(src.getActiveRunId());
        /** 检索问法硬截断到 QUERY，并折叠模型死循环刷屏。 */
        d.setRetrievalQuery(collapseRepeatedPhrase(truncate(src.getRetrievalQuery(), QUERY * 4), QUERY));
        /** 事实依据同样防刷屏。 */
        d.setFactBasis(ContractDomainTextSanitizer.scrub(collapseRepeatedPhrase(truncate(src.getFactBasis(), FACT * 3), FACT), false));
        /** 标题硬截断到 TITLE。 */
        d.setTitle(ContractDomainTextSanitizer.scrub(truncate(src.getTitle(), TITLE), false));
        /** P04 清空阐述；P05 截断阐述。 */
        if (clearElaboration) {
            /** 非空阐述被丢弃时记日志，方便对照模型原始输出。 */
            if (StringUtils.hasText(src.getElaboration())) {
                log.info("P04 清空非空 elaboration, disputeId={}", src.getId());
            }
            /** P04 契约：elaboration 必须是空串。 */
            d.setElaboration("");
        } else {
            /** P05 契约：elaboration 最长 ELAB_P05。 */
            d.setElaboration(ContractDomainTextSanitizer.scrub(truncate(src.getElaboration(), ELAB_P05), false));
        }
        return d;
    }

    /**
     * 折叠短句重复刷屏（模型偶发把 retrievalQuery 同一句复制上百次），再截到 maxLen。
     */
    static String collapseRepeatedPhrase(String value, int maxLen) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String s = value;
        // 从短到长找最小重复单元，避免把「同一句×N」整段当成单元
        for (int n = 6; n <= Math.min(48, s.length() / 3); n++) {
            String unit = s.substring(0, n);
            int count = 1;
            int i = n;
            while (i + n <= s.length() && s.regionMatches(i, unit, 0, n)) {
                count++;
                i += n;
            }
            if (count >= 3 && !isUniformRun(unit)) {
                s = unit;
                break;
            }
        }
        return truncate(s, maxLen);
    }

    /** 单字符刷屏不按死循环短句折叠，避免把测试/正常填充串误伤。 */
    private static boolean isUniformRun(String unit) {
        if (unit == null || unit.isEmpty()) {
            return true;
        }
        char c0 = unit.charAt(0);
        for (int i = 1; i < unit.length(); i++) {
            if (unit.charAt(i) != c0) {
                return false;
            }
        }
        return true;
    }
}
