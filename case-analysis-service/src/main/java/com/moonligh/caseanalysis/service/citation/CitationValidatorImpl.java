package com.moonligh.caseanalysis.service.citation;

import com.moonligh.caseanalysis.domain.citation.CitationCheckResult;
import com.moonligh.caseanalysis.domain.citation.CitationCheckResult.CitationItem;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.SharedLlmPromptNodes;
import com.moonligh.caseanalysis.infra.rag.StatuteArticleLookup;
import com.moonligh.caseanalysis.service.chat.support.AiChatClient;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 抽取《法名》第N条（可含款/项）→ 对照 RAG/法条库 → 主张与条文要旨冲突则净化。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class CitationValidatorImpl implements CitationValidator {

    /** 《法名》第N条[第M款][第K项] */
    private static final Pattern CITATION = Pattern.compile(
            "《([^》]{2,40})》\\s*(?:第)?\\s*([零一二三四五六七八九十百千〇0-9]{1,12})\\s*条"
                    + "(?:\\s*第\\s*([零一二三四五六七八九十百千〇0-9]{1,8})\\s*款)?"
                    + "(?:\\s*(?:第)?\\s*([零一二三四五六七八九十百千〇0-9]{1,8})\\s*项)?");

    private final StatuteArticleLookup statuteArticleLookup;
    private final AiChatClient aiChatClient;
    private final CaseAnalysisPromptCatalog promptCatalog;

    @Override
    public CitationCheckResult validateAndPurify(String content, List<DocumentPanelItem> statuteRefs) {
        if (!StringUtils.hasText(content)) {
            return CitationCheckResult.builder()
                    .passed(true)
                    .contentPurified(false)
                    .content(content)
                    .items(List.of())
                    .build();
        }

        List<Extracted> extracted = extract(content);
        if (extracted.isEmpty()) {
            return CitationCheckResult.builder()
                    .passed(true)
                    .contentPurified(false)
                    .content(content)
                    .items(List.of())
                    .build();
        }

        List<CitationItem> items = new ArrayList<>();
        List<String> invalidSnippets = new ArrayList<>();
        List<String> validSnippets = new ArrayList<>();
        boolean restrictToRefs = !CollectionUtils.isEmpty(statuteRefs);
        for (Extracted e : extracted) {
            boolean inListOrDb = restrictToRefs
                    ? matchRefs(e, statuteRefs)
                    : statuteArticleLookup.exists(e.lawName(), e.articleRaw());
            String semanticReason = null;
            if (inListOrDb) {
                String articleText = resolveArticleContent(e, statuteRefs);
                String claimCtx = claimContext(content, e.snippet());
                semanticReason = CitationClaimSupportChecker.conflictReason(claimCtx, articleText);
                // 局部语境空泛时，回退用全文主张判断（拦截「硬塞条文+套话」）
                if (semanticReason == null
                        && CitationClaimSupportChecker.isVagueClaimContext(claimCtx)) {
                    semanticReason = CitationClaimSupportChecker.conflictReason(content, articleText);
                }
                if (semanticReason == null) {
                    semanticReason = CitationClaimSupportChecker.paragraphItemMismatch(
                            e.paragraphRaw(), e.itemRaw(), articleText);
                }
            }
            boolean valid = inListOrDb && semanticReason == null;
            String reason = null;
            if (!inListOrDb) {
                reason = restrictToRefs ? "不在本次可用法律依据列表中" : "法条库未找到对应条文";
            } else if (semanticReason != null) {
                reason = semanticReason;
            }
            CitationItem item = CitationItem.builder()
                    .citation(e.snippet())
                    .lawName(e.lawName())
                    .articleNo(formatArticleNo(e))
                    .valid(valid)
                    .reason(reason)
                    .build();
            items.add(item);
            if (valid) {
                validSnippets.add(e.snippet());
            } else {
                invalidSnippets.add(e.snippet());
            }
        }

        boolean passed = invalidSnippets.isEmpty();
        String outContent = content;
        boolean purified = false;
        if (!passed) {
            outContent = purify(content, validSnippets, invalidSnippets, items);
            purified = true;
            if (!StringUtils.hasText(outContent) || outContent.equals(content)) {
                outContent = stripInvalid(content, invalidSnippets);
            }
        }

        log.info("引用核验完成，total={}, invalid={}, purified={}",
                items.size(), invalidSnippets.size(), purified);
        return CitationCheckResult.builder()
                .passed(passed)
                .contentPurified(purified)
                .content(outContent)
                .items(items)
                .build();
    }

    private String purify(String content,
                          List<String> valid,
                          List<String> invalid,
                          List<CitationItem> items) {
        try {
            StringBuilder invalidDetail = new StringBuilder();
            for (CitationItem it : items) {
                if (it != null && !it.isValid()) {
                    invalidDetail.append("- ").append(it.getCitation());
                    if (StringUtils.hasText(it.getReason())) {
                        invalidDetail.append("（").append(it.getReason()).append("）");
                    }
                    invalidDetail.append('\n');
                }
            }
            String user = promptCatalog.sharedPrompt(
                    SharedLlmPromptNodes.CITATION_PURIFY_USER,
                    Map.of(
                            "valid", valid.isEmpty() ? "（无）" : String.join("\n", valid),
                            "invalid",
                            invalidDetail.isEmpty()
                                    ? String.join("\n", invalid)
                                    : invalidDetail.toString().trim(),
                            "content", content));
            String system = promptCatalog.sharedPrompt(SharedLlmPromptNodes.CITATION_PURIFY);
            if (!StringUtils.hasText(system) || !StringUtils.hasText(user)) {
                log.warn("引用净化提示词未配置，降级为字符串删除");
                return stripInvalid(content, invalid);
            }
            String out = aiChatClient.chat(LlmCallStageEnum.DRAFT_CITATION_CLEAN, system, user);
            return StringUtils.hasText(out) ? out.trim() : content;
        } catch (Exception e) {
            log.warn("引用净化 LLM 失败，降级为字符串删除，message={}", e.getMessage());
            return stripInvalid(content, invalid);
        }
    }

    private String resolveArticleContent(Extracted e, List<DocumentPanelItem> statuteRefs) {
        if (!CollectionUtils.isEmpty(statuteRefs)) {
            for (DocumentPanelItem ref : statuteRefs) {
                if (ref == null || !StringUtils.hasText(ref.getContent())) {
                    continue;
                }
                if (matchSingleRef(e, ref)) {
                    return ref.getContent();
                }
            }
        }
        Optional<String> fromDb = statuteArticleLookup.findContent(e.lawName(), e.articleRaw());
        return fromDb.orElse(null);
    }

    private static String claimContext(String content, String snippet) {
        int idx = content.indexOf(snippet);
        if (idx < 0) {
            return content;
        }
        int start = idx;
        while (start > 0) {
            char c = content.charAt(start - 1);
            if (c == '。' || c == '\n' || c == '；' || c == '!') {
                break;
            }
            start--;
            if (idx - start > 180) {
                break;
            }
        }
        int end = idx + snippet.length();
        while (end < content.length()) {
            char c = content.charAt(end);
            end++;
            if (c == '。' || c == '\n') {
                break;
            }
            if (end - idx > 180) {
                break;
            }
        }
        return content.substring(start, end);
    }

    private static String formatArticleNo(Extracted e) {
        StringBuilder sb = new StringBuilder("第").append(e.articleRaw()).append("条");
        if (StringUtils.hasText(e.paragraphRaw())) {
            sb.append("第").append(e.paragraphRaw()).append("款");
        }
        if (StringUtils.hasText(e.itemRaw())) {
            sb.append("第").append(e.itemRaw()).append("项");
        }
        return sb.toString();
    }

    private static String stripInvalid(String content, List<String> invalid) {
        String out = content;
        for (String snip : invalid) {
            if (StringUtils.hasText(snip)) {
                out = out.replace(snip, "");
            }
        }
        return out.replaceAll("[ \\t]{2,}", " ").trim();
    }

    private static boolean matchRefs(Extracted e, List<DocumentPanelItem> statuteRefs) {
        if (CollectionUtils.isEmpty(statuteRefs)) {
            return false;
        }
        for (DocumentPanelItem ref : statuteRefs) {
            if (matchSingleRef(e, ref)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchSingleRef(Extracted e, DocumentPanelItem ref) {
        if (ref == null || !StringUtils.hasText(ref.getName())) {
            return false;
        }
        String law = e.lawName();
        boolean lawOk = ref.getName().contains(law) || law.contains(ref.getName().replace("中华人民共和国", ""));
        String digits = StatuteArticleLookup.digitsOnly(e.articleRaw());
        String refDigits = StatuteArticleLookup.digitsOnly(ref.getArticleNo());
        boolean artOk = StringUtils.hasText(digits) && digits.equals(refDigits)
                || (StringUtils.hasText(ref.getArticleNo()) && ref.getArticleNo().contains(e.articleRaw()));
        return lawOk && artOk;
    }

    private static List<Extracted> extract(String content) {
        Matcher m = CITATION.matcher(content);
        Set<String> seen = new LinkedHashSet<>();
        List<Extracted> out = new ArrayList<>();
        while (m.find()) {
            String snippet = m.group(0);
            if (!seen.add(snippet)) {
                continue;
            }
            out.add(new Extracted(
                    snippet,
                    m.group(1).trim(),
                    m.group(2).trim(),
                    emptyToNull(m.group(3)),
                    emptyToNull(m.group(4))));
        }
        return out;
    }

    private static String emptyToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }

    private record Extracted(String snippet,
                             String lawName,
                             String articleRaw,
                             String paragraphRaw,
                             String itemRaw) {
    }
}
