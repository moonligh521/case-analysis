package com.moonligh.caseanalysis.infra.ocr;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.caprompt.MaterialPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot;
import com.moonligh.caseanalysis.infra.dashscope.BailianChatFactory;
import com.moonligh.caseanalysis.infra.dashscope.DashScopeCredentialCatalog;
import com.moonligh.caseanalysis.infra.dashscope.OcrModelLookup;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsagePromptContext;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.StringUtils;

/**
 * 阿里云 DashScope 多模态 OCR：按版面策略切换 Prompt。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class DashScopeVisionOcrClient implements PageOcrEngine {

    private final BailianChatFactory bailianChatFactory;
    private final DashScopeCredentialCatalog credentialCatalog;
    private final OcrProperties ocrProperties;
    private final OcrModelLookup modelCatalog;
    private final MaterialPromptCatalog promptCatalog;

    public boolean isEnabled() {
        if (!ocrProperties.isEnabled()) {
            return false;
        }
        if (!"dashscope".equalsIgnoreCase(trim(ocrProperties.getProvider()))) {
            return false;
        }
        return hasCredentials();
    }

    @Override public String engineCode() { return "dashscope"; }
    @Override public boolean available() { return hasCredentials(); }
    @Override public OcrEngineCapabilities capabilities() { return OcrEngineCapabilities.builder()
            .promptAware(true).build(); }
    @Override public PageOcrResult recognize(OcrRequest request) {
        long started = System.currentTimeMillis();
        Optional<String> text = recognizeImage(request);
        return PageOcrResult.builder().engine(engineCode())
                .model(StringUtils.hasText(request.getModelOverride()) ? request.getModelOverride() : ocrProperties.getModel())
                .status(text.isPresent() ? OcrRunStatus.SUCCESS : OcrRunStatus.EMPTY)
                .rawText(text.orElse("")).blocks(java.util.List.of())
                .elapsedMs(System.currentTimeMillis() - started).warnings(java.util.List.of()).build();
    }

    /** 凭证是否可用（忽略当前 provider，供 Paddle 失败时兜底）。 */
    public boolean hasCredentials() {
        DashScopeCredentialCatalog.Cred cred = credentialCatalog.current();
        return cred != null && StringUtils.hasText(cred.apiKey());
    }

    /** 在页任务提交前预取并固定本附件会使用到的提示词快照。 */
    public void freezePromptBatch(OcrPromptContext.Batch batch, List<Integer> pageNos) {
        OcrPromptContext.freeze(batch, promptCatalog, pageNos);
    }

    public Optional<String> recognizeImage(byte[] imageBytes, String mimeType) {
        return recognizeImage(imageBytes, mimeType, null, OcrPromptStrategy.DEFAULT);
    }

    public Optional<String> recognizeImage(byte[] imageBytes, String mimeType, String modelOverride) {
        return recognizeImage(imageBytes, mimeType, modelOverride, OcrPromptStrategy.DEFAULT);
    }

    public Optional<String> recognizeImage(
            byte[] imageBytes, String mimeType, String modelOverride, OcrPromptStrategy strategy) {
        return recognizeImage(OcrRequest.builder()
                .image(imageBytes)
                .mimeType(mimeType)
                .modelOverride(modelOverride)
                .promptStrategy(strategy == null ? OcrPromptStrategy.DEFAULT : strategy)
                .pageNo(1)
                .build());
    }

    public Optional<String> recognizeImage(OcrRequest request) {
        if (request == null || request.getImage() == null || request.getImage().length == 0) {
            return Optional.empty();
        }
        if (!isEnabled() && !hasCredentials()) {
            log.warn("DashScope OCR 未启用：检查 legal-ai.ocr.provider 与百炼提供商默认凭证/yml api-key");
            return Optional.empty();
        }
        String mimeRaw = StringUtils.hasText(request.getMimeType()) ? request.getMimeType() : "image/png";
        MimeType mime = MimeTypeUtils.parseMimeType(mimeRaw);
        String model = StringUtils.hasText(request.getModelOverride())
                ? request.getModelOverride().trim()
                : firstNonBlank(modelCatalog.ocrModelName(), ocrProperties.getModel(), "qwen3.8-max");
        PromptSnapshot snap = resolveSnapshot(request);
        byte[] imageBytes = request.getImage();
        OcrPromptStrategy strategy = request.getPromptStrategy() == null
                ? OcrPromptStrategy.DEFAULT
                : request.getPromptStrategy();
        ByteArrayResource resource = new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return "ocr." + extensionFromMime(mimeRaw);
            }
        };
        return LlmUsagePromptContext.runWith(snap, () -> {
            try {
                var promptBuilder = bailianChatFactory
                        .multimodalClient(LlmCallStageEnum.OCR_PAGE, model)
                        .prompt()
                        .options(DashScopeChatOptions.builder()
                                .model(model)
                                .multiModel(true));
                String content;
                if (StringUtils.hasText(snap.userPrompt())) {
                    content = promptBuilder
                            .system(snap.systemPrompt())
                            .user(u -> u.text(snap.userPrompt()).media(mime, resource))
                            .call()
                            .content();
                } else {
                    String legacy = StringUtils.hasText(snap.systemPrompt())
                            ? snap.systemPrompt()
                            : resolveLegacyPrompt(strategy);
                    content = promptBuilder
                            .user(u -> u.text(legacy).media(mime, resource))
                            .call()
                            .content();
                }
                String text = stripCodeFence(content);
                if (!StringUtils.hasText(text)) {
                    log.warn("DashScope OCR 响应无文本，model={}, strategy={}", model, strategy);
                    return Optional.<String>empty();
                }
                log.info("DashScope OCR 完成，model={}, strategy={}, chars={}", model, strategy, text.length());
                return Optional.of(text.trim());
            } catch (Exception e) {
                String msg = e.getMessage() == null ? "" : e.getMessage();
                if (msg.contains("DataInspectionFailed") || msg.contains("inappropriate content")) {
                    log.warn("DashScope OCR 被内容安全拦截，model={}, strategy={}", model, strategy);
                } else {
                    log.warn("DashScope OCR 失败，model={}, strategy={}, message={}", model, strategy, msg);
                }
                return Optional.<String>empty();
            }
        });
    }

    PromptSnapshot resolveSnapshot(OcrRequest request) {
        if (request != null && request.getPromptBatch() != null) {
            OcrPromptStrategy strategy = request.getPromptStrategy() == null
                    ? OcrPromptStrategy.DEFAULT : request.getPromptStrategy();
            return OcrPromptContext.snapshot(request.getPromptBatch(), promptCatalog, strategy,
                    Math.max(1, request.getPageNo()));
        }
        if (promptCatalog == null) {
            log.error("MaterialPromptCatalog 缺失，OCR 无代码兜底稿");
            return OcrPromptContext.emptySnapshot();
        }
        Integer documentType = DocumentDraftOcrHint.current();
        if (documentType != null) {
            String typed = promptCatalog.documentOcrPrompt(documentType);
            if (StringUtils.hasText(typed)) {
                return new PromptSnapshot(
                        "WF_DOCUMENT_OCR",
                        "OC",
                        "",
                        "",
                        typed,
                        "",
                        null,
                        null);
            }
        }
        OcrPromptStrategy st = request.getPromptStrategy() == null
                ? OcrPromptStrategy.DEFAULT
                : request.getPromptStrategy();
        return OcrPromptContext.snapshot(promptCatalog, st, Math.max(1, request.getPageNo()));
    }

    String resolveLegacyPrompt(OcrPromptStrategy strategy) {
        if (promptCatalog != null) {
            OcrPromptStrategy st = strategy == null ? OcrPromptStrategy.DEFAULT : strategy;
            return promptCatalog.materialPrompt(st.aliasCode());
        }
        return "";
    }

    /** @deprecated 使用 {@link #resolveLegacyPrompt(OcrPromptStrategy)} */
    String resolvePrompt(OcrPromptStrategy strategy) {
        return resolveLegacyPrompt(strategy);
    }

    static String stripCodeFence(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl > 0) {
                s = s.substring(firstNl + 1);
            }
            int end = s.lastIndexOf("```");
            if (end >= 0) {
                s = s.substring(0, end);
            }
        }
        return s.trim();
    }

    private static String extensionFromMime(String mime) {
        String m = mime == null ? "" : mime.toLowerCase();
        if (m.contains("jpeg") || m.contains("jpg")) {
            return "jpg";
        }
        if (m.contains("webp")) {
            return "webp";
        }
        if (m.contains("gif")) {
            return "gif";
        }
        return "png";
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return "";
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
