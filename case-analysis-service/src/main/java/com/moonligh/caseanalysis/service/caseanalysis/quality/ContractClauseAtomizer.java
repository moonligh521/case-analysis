package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import org.springframework.util.StringUtils;

/** P03 付款条件只保留本条的触发、金额、期限；账户/开票主体等附随信息不污染条件上下文。 */
public final class ContractClauseAtomizer {
    private static final List<String> ANCILLARY_MARKERS = List.of("乙方账户信息", "甲方开票信息", "开户行", "银行账号", "统一社会信用代码", "单位注册地址");
    private static final int MAX_CONDITION_CHARS = 900;

    private ContractClauseAtomizer() {}

    public static void atomize(ContractPaymentPhase phase) {
        if (phase == null || !StringUtils.hasText(phase.getConditions())) return;
        String text = phase.getConditions().replace('\u00a0', ' ').trim();
        int cut = text.length();
        for (String marker : ANCILLARY_MARKERS) {
            int idx = text.indexOf(marker);
            if (idx >= 0) cut = Math.min(cut, idx);
        }
        // OCR 常把第 4 页标题拆成带空格或换行的字符；规范化后再找一次，保证共同出口一定截断。
        String normalized = text.replaceAll("[\\s：:]", "");
        for (String marker : ANCILLARY_MARKERS) {
            int idx = normalized.indexOf(marker.replaceAll("[\\s：:]", ""));
            if (idx >= 0) {
                int original = originalIndexByNormalizedOffset(text, idx);
                if (original >= 0) cut = Math.min(cut, original);
            }
        }
        text = text.substring(0, cut).trim();
        if (text.length() > MAX_CONDITION_CHARS) text = text.substring(0, MAX_CONDITION_CHARS).trim();
        phase.setConditions(text);
    }

    private static int originalIndexByNormalizedOffset(String text, int normalizedOffset) {
        int seen = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '：' || c == ':') continue;
            if (seen++ == normalizedOffset) return i;
        }
        return -1;
    }
}
