package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.infra.caprompt.MaterialPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptNodes;
import com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 附件 OCR 批次内钉扎提示词版本：同 alias 各页 system 版本一致，user 按页渲染。
 */
public final class OcrPromptContext {

    private static final ThreadLocal<Batch> BATCH = new ThreadLocal<>();

    private OcrPromptContext() {}

    public static void begin(String fileName, int pageTotal) {
        BATCH.set(new Batch(fileName == null ? "" : fileName, Math.max(0, pageTotal), new HashMap<>()));
    }

    public static void clear() {
        BATCH.remove();
    }

    /** 供提交到共享页线程池前捕获；不得依赖 worker ThreadLocal。 */
    public static Batch currentBatch() {
        return BATCH.get();
    }

    public static <T> T runWith(Batch batch, Supplier<T> body) {
        Batch previous = BATCH.get();
        if (batch == null) BATCH.remove(); else BATCH.set(batch);
        try {
            return body.get();
        } finally {
            if (previous == null) BATCH.remove(); else BATCH.set(previous);
        }
    }

    /**
     * 在提交 OCR 页任务前冻结所有“页码 × OCR 策略”的 system/user 组合，
     * 防止后台发布发生在同一附件识别中途时混用版本。
     */
    public static void freeze(Batch batch, MaterialPromptCatalog catalog, List<Integer> pageNos) {
        if (batch == null || catalog == null || pageNos == null) return;
        for (Integer pageNo : pageNos) {
            for (OcrPromptStrategy strategy : OcrPromptStrategy.values()) {
                snapshot(batch, catalog, strategy, pageNo == null ? 1 : pageNo);
            }
        }
    }

    public static <T> T run(String fileName, int pageTotal, Supplier<T> body) {
        begin(fileName, pageTotal);
        try {
            return body.get();
        } finally {
            clear();
        }
    }

    public static void run(String fileName, int pageTotal, Runnable body) {
        run(fileName, pageTotal, () -> {
            body.run();
            return null;
        });
    }

    public static PromptSnapshot snapshot(
            MaterialPromptCatalog catalog, OcrPromptStrategy strategy, int pageNo) {
        if (catalog == null || strategy == null) {
            return emptySnapshot();
        }
        String alias = strategy.aliasCode();
        return snapshot(BATCH.get(), catalog, strategy, pageNo);
    }

    public static PromptSnapshot snapshot(
            Batch batch, MaterialPromptCatalog catalog, OcrPromptStrategy strategy, int pageNo) {
        if (catalog == null || strategy == null) {
            return emptySnapshot();
        }
        String alias = strategy.aliasCode();
        Map<String, String> vars = pageVars(batch, strategy, pageNo);
        if (batch == null) {
            return catalog.materialSnapshot(alias, CaseAnalysisPromptNodes.OCR_DEFAULT_USER, vars);
        }
        return batch.snapshots.computeIfAbsent(
                alias + "#" + Math.max(1, pageNo),
                ignored -> catalog.materialSnapshot(alias, CaseAnalysisPromptNodes.OCR_DEFAULT_USER, vars));
    }

    public static PromptSnapshot emptySnapshot() {
        return new PromptSnapshot("", "", "", "", "", "", null, null);
    }

    private static Map<String, String> pageVars(Batch batch, OcrPromptStrategy strategy, int pageNo) {
        Map<String, String> vars = new HashMap<>();
        vars.put("file_name", batch == null ? "" : batch.fileName);
        vars.put("page_no", String.valueOf(Math.max(1, pageNo)));
        vars.put("page_total", String.valueOf(batch == null ? 0 : batch.pageTotal));
        vars.put("layout_kind", strategy.name());
        return vars;
    }

    public static final class Batch {
        final String fileName;
        final int pageTotal;
        final Map<String, PromptSnapshot> snapshots;

        Batch(String fileName, int pageTotal, Map<String, PromptSnapshot> systemMeta) {
            this.fileName = fileName;
            this.pageTotal = pageTotal;
            this.snapshots = new ConcurrentHashMap<>(systemMeta);
        }
    }
}
