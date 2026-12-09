package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import org.springframework.util.StringUtils;

/**
 * 识别缓存指纹：同文件换模型/Prompt/版面策略不得误命中旧结果。
 */
public final class RecognitionFingerprint {

    private RecognitionFingerprint() {}

    /**
     * 缓存 _id / 内存键：pipeline:hash:provider:model:prompt:layout
     */
    public static String cacheKey(String contentHash, OcrProperties props) {
        String hash = normalize(contentHash);
        if (!StringUtils.hasText(hash)) {
            return "";
        }
        return String.join(
                ":",
                normalize(props == null ? null : props.getRecognizePipelineVersion(), "v1"),
                hash,
                normalize(props == null ? null : props.getProvider(), "-"),
                normalize(props == null ? null : props.getModel(), "-"),
                normalize(props == null ? null : props.getRecognizePromptVersion(), "-"),
                normalize(props == null ? null : props.getLayoutVersion(), "-"),
                normalize(props == null ? null : props.getRendererVersion(), "-"),
                normalize(props == null ? null : props.getPreprocessVersion(), "-"),
                normalize(props == null ? null : props.getTableModelVersion(), "-"),
                normalize(props == null ? null : props.getSealModelVersion(), "-"),
                normalize(props == null ? null : props.getLegalRuleVersion(), "-"),
                normalize(props == null ? null : props.getConfidenceVersion(), "-"),
                normalize(props == null ? null : props.getRoutingPolicyVersion(), "-"),
                normalize(props == null ? null : props.getReconcileVersion(), "-"));
    }

    public static String describe(OcrProperties props) {
        if (props == null) {
            return "n/a";
        }
        return normalize(props.getProvider(), "-")
                + "/"
                + normalize(props.getModel(), "-")
                + "/"
                + normalize(props.getRecognizePromptVersion(), "-")
                + "/"
                + normalize(props.getLayoutVersion(), "-")
                + "/"
                + normalize(props.getPreprocessVersion(), "-")
                + "/"
                + normalize(props.getLegalRuleVersion(), "-")
                + "/"
                + normalize(props.getConfidenceVersion(), "-");
    }

    private static String normalize(String raw) {
        return normalize(raw, "");
    }

    private static String normalize(String raw, String fallback) {
        if (!StringUtils.hasText(raw)) {
            return fallback;
        }
        return raw.trim().toLowerCase().replace(':', '_');
    }
}
