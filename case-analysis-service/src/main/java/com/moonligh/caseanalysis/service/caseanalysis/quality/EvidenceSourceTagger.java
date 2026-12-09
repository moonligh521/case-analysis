package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSourceKind;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 事实/要点依据标签：解析与格式化「[文件]|[AI分析]|[法条检索]|[案例检索]」。
 * <p>确定事实溯源优先「[用户陈述]」「[材料:文件名]」；展示徽章为文件名或「用户录入」，
 * 不可因合同书名号误标法条。</p>
 */
public final class EvidenceSourceTagger {

    private static final Pattern PREFIX = Pattern.compile(
            "^\\[(文件|AI分析|法条检索|案例检索|MATERIAL|INFERRED|USER|PROJECT|STATUTE|CASE)]\\s*",
            Pattern.CASE_INSENSITIVE);
    /** P03 信源标记：用户录入 / 材料引用（可叠加）。 */
    private static final Pattern P03_PROVENANCE = Pattern.compile(
            "^(\\[用户陈述]|\\[材料:[^\\]]+])+\\s*");
    private static final Pattern MATERIAL_NAME = Pattern.compile("\\[材料:([^\\]]+)]");
    private static final Pattern PAGE_HINT =
            Pattern.compile("p\\.\\s*\\d+|第\\s*\\d+\\s*页|\\.pdf|\\.docx|附件|\\[材料:", Pattern.CASE_INSENSITIVE);
    /**
     * 仅法律类书名号或明确法条引用；《采购合同书》等合同名不得命中。
     */
    private static final Pattern STATUTE_HINT =
            Pattern.compile(
                    "《[^》]{0,40}?(?:民法典|诉讼法|合同法|公司法|刑法|条例|规定|办法|解释|通则|规则|法典)[^》]{0,20}》"
                            + "|(?:民法典|司法解释).{0,12}第\\s*[零一二三四五六七八九十百千0-9]+\\s*条");
    private static final Pattern CASE_HINT =
            Pattern.compile("[（(]\\s*20\\d{2}\\s*[）)].{0,40}号|裁判文书|类案");

    private EvidenceSourceTagger() {}

    public record Tagged(EvidenceSourceKind kind, String text) {}

    public static Tagged parse(String raw) {
        if (!StringUtils.hasText(raw)) {
            return new Tagged(EvidenceSourceKind.AI_ANALYSIS, "");
        }
        String t = raw.trim();
        Matcher m = PREFIX.matcher(t);
        if (m.find()) {
            EvidenceSourceKind k = EvidenceSourceKind.fromCodeOrLabel(m.group(1));
            String body = t.substring(m.end()).trim();
            return new Tagged(k != null ? k : EvidenceSourceKind.AI_ANALYSIS, body);
        }
        // P03：[用户陈述] / [材料:…] 保留在正文，徽章映射到四态（勿走合同书名号→法条误判）
        if (P03_PROVENANCE.matcher(t).find() || t.contains("[用户陈述]") || t.contains("[材料:")) {
            return new Tagged(inferFromProvenance(t), t);
        }
        return new Tagged(infer(t), t);
    }

    public static String format(EvidenceSourceKind kind, String text) {
        EvidenceSourceKind k = kind == null ? EvidenceSourceKind.AI_ANALYSIS : kind;
        String body = text == null ? "" : text.trim();
        if (!StringUtils.hasText(body)) {
            return "[" + k.label() + "]";
        }
        Tagged already = parse(body);
        // 已是标准四态前缀则剥掉再挂；P03 溯源标记留在 body
        if (PREFIX.matcher(body).find()) {
            body = already.text();
        }
        return "[" + k.label() + "] " + body;
    }

    /** 无显式标签时的启发式；默认 AI分析，避免未核材料却标成文件。 */
    public static EvidenceSourceKind infer(String text) {
        if (!StringUtils.hasText(text)) {
            return EvidenceSourceKind.AI_ANALYSIS;
        }
        if (CASE_HINT.matcher(text).find()) {
            return EvidenceSourceKind.CASE_SEARCH;
        }
        if (PAGE_HINT.matcher(text).find()) {
            return EvidenceSourceKind.FILE;
        }
        if (STATUTE_HINT.matcher(text).find()) {
            return EvidenceSourceKind.STATUTE_SEARCH;
        }
        return EvidenceSourceKind.AI_ANALYSIS;
    }

    private static EvidenceSourceKind inferFromProvenance(String text) {
        if (text.contains("[材料:") || PAGE_HINT.matcher(text).find()) {
            return EvidenceSourceKind.FILE;
        }
        if (text.contains("[用户陈述]")) {
            return EvidenceSourceKind.USER_INPUT;
        }
        return infer(text);
    }

    /** 是否有材料/用户锚点，可作为「确定事实」进入 facts。 */
    public static boolean isAnchoredFact(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String t = raw.trim();
        if (t.contains("[材料:") || t.contains("[用户陈述]")) {
            return StringUtils.hasText(stripTechnicalPrefixes(t));
        }
        Tagged parsed = parse(t);
        return (parsed.kind() == EvidenceSourceKind.FILE || parsed.kind() == EvidenceSourceKind.USER_INPUT)
                && StringUtils.hasText(parsed.text());
    }

    /**
     * 展示用徽章：材料文件名（可含页码）或「用户录入」；无锚点时回落四态标签（仅兼容）。
     */
    public static String displayBadge(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "用户录入";
        }
        String t = raw.trim();
        Matcher mat = MATERIAL_NAME.matcher(t);
        if (mat.find()) {
            return mat.group(1).trim();
        }
        if (t.contains("[用户陈述]")) {
            return "用户录入";
        }
        Tagged parsed = parse(t);
        return parsed.kind() == null ? "用户录入" : parsed.kind().label();
    }

    /** 剥掉四态前缀与 P03 溯源标记，得到事实正文。 */
    public static String stripTechnicalPrefixes(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String t = raw.trim();
        Matcher prefix = PREFIX.matcher(t);
        if (prefix.find()) {
            t = t.substring(prefix.end()).trim();
        }
        Matcher p03 = P03_PROVENANCE.matcher(t);
        if (p03.find()) {
            t = t.substring(p03.end()).trim();
        }
        // 正文中残留的嵌套溯源标记再剥一层
        p03 = P03_PROVENANCE.matcher(t);
        if (p03.find()) {
            t = t.substring(p03.end()).trim();
        }
        return t;
    }

    /**
     * 保证可展示的溯源形态：已有 [材料:]/[用户陈述] 则保留，不再包一层 [AI分析]/[文件]。
     * 否则补四态前缀（兼容旧数据）。
     */
    public static String ensureTagged(String raw) {
        if (!StringUtils.hasText(raw)) {
            return raw == null ? "" : raw;
        }
        String t = raw.trim();
        if (t.contains("[材料:") || t.contains("[用户陈述]")) {
            // 若被错误包成 [AI分析] [用户陈述] …，剥掉外层四态，保留溯源
            Matcher outer = PREFIX.matcher(t);
            if (outer.find()) {
                String inner = t.substring(outer.end()).trim();
                if (inner.contains("[材料:") || inner.contains("[用户陈述]")) {
                    return inner;
                }
            }
            return t;
        }
        Tagged parsed = parse(t);
        return format(parsed.kind(), parsed.text());
    }
}
