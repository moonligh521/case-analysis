package com.moonligh.caseanalysis.infra.docparse;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.caprompt.MaterialPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptNodes;
import com.moonligh.caseanalysis.infra.dashscope.BailianChatFactory;
import com.moonligh.caseanalysis.infra.dashscope.DashScopeCredentialCatalog;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.StringUtils;

/**
 * P3：VL 版面预检（只标种类与框，不编造正文）。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class PageLayoutVlAnalyzer {

    private static final Pattern JSON_OBJ = Pattern.compile("\\{[\\s\\S]*\\}");

    private final BailianChatFactory bailianChatFactory;
    private final DashScopeCredentialCatalog credentialCatalog;
    private final OcrProperties ocrProperties;
    private final MaterialPromptCatalog promptCatalog;

    public boolean isEnabled() {
        if (!ocrProperties.isLayoutVlEnabled()) {
            return false;
        }
        DashScopeCredentialCatalog.Cred cred = credentialCatalog.current();
        return cred != null && StringUtils.hasText(cred.apiKey());
    }

    public Optional<VlLayout> analyze(byte[] pngBytes) {
        if (!isEnabled() || pngBytes == null || pngBytes.length == 0) {
            return Optional.empty();
        }
        String model = StringUtils.hasText(ocrProperties.getFallbackModel())
                ? ocrProperties.getFallbackModel().trim()
                : (StringUtils.hasText(ocrProperties.getModel()) ? ocrProperties.getModel() : "qwen-vl-max");
        try {
            ByteArrayResource resource = new ByteArrayResource(pngBytes) {
                @Override
                public String getFilename() {
                    return "layout.png";
                }
            };
            String content = bailianChatFactory
                    .multimodalClient(LlmCallStageEnum.OCR_LAYOUT, model)
                    .prompt()
                    .options(DashScopeChatOptions.builder()
                            .model(model)
                            .multiModel(true))
                    .user(u -> u.text(layoutPrompt()).media(MimeTypeUtils.IMAGE_PNG, resource))
                    .call()
                    .content();
            return parse(content);
        } catch (Exception e) {
            log.warn("VL 版面预检失败 message={}", e.getMessage());
            return Optional.empty();
        }
    }

    private String layoutPrompt() {
        if (promptCatalog != null) {
            return promptCatalog.materialPrompt(CaseAnalysisPromptNodes.LAYOUT_VL);
        }
        log.error("MaterialPromptCatalog 缺失，VL 版面无代码兜底稿");
        return "";
    }

    static Optional<VlLayout> parse(String raw) {
        if (!StringUtils.hasText(raw)) {
            return Optional.empty();
        }
        Matcher m = JSON_OBJ.matcher(raw);
        if (!m.find()) {
            return Optional.empty();
        }
        String json = m.group();
        PageLayoutKind kind = parseKind(extractString(json, "pageKind"));
        double conf = extractDouble(json, "confidence", 0.6);
        List<RegionBox> regions = parseRegions(json);
        return Optional.of(new VlLayout(kind, conf, regions));
    }

    private static List<RegionBox> parseRegions(String json) {
        List<RegionBox> out = new ArrayList<>();
        int idx = json.indexOf("\"regions\"");
        if (idx < 0) {
            return out;
        }
        int arrStart = json.indexOf('[', idx);
        if (arrStart < 0) {
            return out;
        }
        int depth = 0;
        int arrEnd = -1;
        for (int i = arrStart; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) {
                    arrEnd = i;
                    break;
                }
            }
        }
        if (arrEnd < 0) {
            return out;
        }
        String arr = json.substring(arrStart + 1, arrEnd);
        int from = 0;
        while (out.size() < 4) {
            int oStart = arr.indexOf('{', from);
            if (oStart < 0) {
                break;
            }
            int oDepth = 0;
            int oEnd = -1;
            for (int i = oStart; i < arr.length(); i++) {
                char c = arr.charAt(i);
                if (c == '{') {
                    oDepth++;
                } else if (c == '}') {
                    oDepth--;
                    if (oDepth == 0) {
                        oEnd = i;
                        break;
                    }
                }
            }
            if (oEnd < 0) {
                break;
            }
            String o = arr.substring(oStart, oEnd + 1);
            from = oEnd + 1;
            PageLayoutKind k = parseKind(extractString(o, "kind"));
            double[] bbox = extractBbox(o);
            if (bbox != null && bbox[2] > 0.05 && bbox[3] > 0.05) {
                out.add(new RegionBox(k, bbox[0], bbox[1], bbox[2], bbox[3]));
            }
        }
        return out;
    }

    private static double[] extractBbox(String obj) {
        Matcher m = Pattern.compile("\"bbox\"\\s*:\\s*\\[([^\\]]+)\\]").matcher(obj);
        if (!m.find()) {
            return null;
        }
        String[] parts = m.group(1).split(",");
        if (parts.length < 4) {
            return null;
        }
        try {
            double x = Double.parseDouble(parts[0].trim());
            double y = Double.parseDouble(parts[1].trim());
            double w = Double.parseDouble(parts[2].trim());
            double h = Double.parseDouble(parts[3].trim());
            return new double[] {
                clamp01(x), clamp01(y), clamp01(w), clamp01(h)
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String extractString(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }

    private static double extractDouble(String json, String key, double def) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*([0-9.]+)").matcher(json);
        if (!m.find()) {
            return def;
        }
        try {
            return Double.parseDouble(m.group(1));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static PageLayoutKind parseKind(String raw) {
        if (!StringUtils.hasText(raw)) {
            return PageLayoutKind.UNKNOWN;
        }
        String k = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        try {
            return PageLayoutKind.valueOf(k);
        } catch (Exception e) {
            return PageLayoutKind.UNKNOWN;
        }
    }

    private static double clamp01(double v) {
        if (v < 0) {
            return 0;
        }
        if (v > 1) {
            return 1;
        }
        return v;
    }

    public record VlLayout(PageLayoutKind kind, double confidence, List<RegionBox> regions) {}

    public record RegionBox(PageLayoutKind kind, double x, double y, double w, double h) {}
}
