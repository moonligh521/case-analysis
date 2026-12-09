package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** P03 事实文本质量规则：纯函数，不访问数据库或模型。 */
final class P03FactTextPolicy {

    private static final Pattern ATTACHMENT_CHROME = Pattern.compile(
            "【附件：[^】]*】");

    private static final Pattern MEANINGFUL_CHAR = Pattern.compile("[\\u4e00-\\u9fff0-9]");

    private static final Pattern BUSINESS_SIGNAL = Pattern.compile(
            "金额|元|万|日期|年|月|日|主体|合同|付款|验收|交付|签收|整改|质量|发票|质保|签章|培训|资料|设备|项目|总包|施工");

    private static final Pattern WEAK_LABEL_PREFIX = Pattern.compile(
            "^(?:验收单位签章|验收单位|施工单位|监理单位|签章|日期)[：:]\\s*(.*)$");

    private static final Pattern EVIDENCE_VALUE = Pattern.compile(
            "年|月|日|合格|完成|整改|签收|合同|总包|结论|培训|资料|设备|项目|关联|终验|初验|到货");

    private P03FactTextPolicy() {
    }

    static String stripAttachmentChrome(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return ATTACHMENT_CHROME.matcher(text).replaceAll("").trim();
    }

    static boolean isAttachmentChromeOnly(String text) {
        if (!StringUtils.hasText(text)) {
            return true;
        }
        String stripped = stripAttachmentChrome(text);
        return !StringUtils.hasText(stripped) || isOnlyPunctuationOrPageRef(stripped);
    }

    static boolean isMeaningfulEvidence(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String clean = stripAttachmentChrome(text);
        if (!StringUtils.hasText(clean) || isOnlyPunctuationOrPageRef(clean)) {
            return false;
        }
        int meaningfulCount = countMeaningfulChars(clean);
        if (meaningfulCount < 8) {
            return hasBusinessSignal(clean);
        }
        return true;
    }

    static boolean hasBusinessSignal(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        return BUSINESS_SIGNAL.matcher(text).find();
    }

    static boolean isWeakAcceptanceLabel(String text) {
        if (!StringUtils.hasText(text)) {
            return true;
        }
        String clean = stripAttachmentChrome(text).replaceAll("\\s+", "");
        if (!StringUtils.hasText(clean)) {
            return true;
        }
        var matcher = WEAK_LABEL_PREFIX.matcher(clean);
        if (!matcher.matches()) {
            return false;
        }
        String value = matcher.group(1);
        if (!StringUtils.hasText(value)) {
            return true;
        }
        if (EVIDENCE_VALUE.matcher(value).find()) {
            return false;
        }
        return value.length() <= 12;
    }

    static String normalizeForDedup(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return stripAttachmentChrome(text)
                .replaceAll("\\s+", "")
                .replaceAll("[，。；、：！？,.;:!?]", "");
    }

    private static int countMeaningfulChars(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (MEANINGFUL_CHAR.matcher(String.valueOf(text.charAt(i))).find()) {
                count++;
            }
        }
        return count;
    }

    private static boolean isOnlyPunctuationOrPageRef(String text) {
        String stripped = text.replaceAll("[\\p{Punct}\\s\\u3000]", "");
        if (!StringUtils.hasText(stripped)) {
            return true;
        }
        return stripped.matches("(?i)[\\d/\\.pdfdocxlsx]+");
    }
}
