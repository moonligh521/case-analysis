package com.moonligh.caseanalysis.analysis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 按 Tab 白名单编译上下文。付款计划等不可裁剪字段只分片不删除。 */
public final class ResultTabContextCatalog {

    private ResultTabContextCatalog() {}

    public static TabContextPolicy of(String tabCode) {
        return new Policy(tabCode == null ? "" : tabCode);
    }

    /** 节点禁止注入字段（供 {@code ResultContextAssembler} 复用，勿另造平行目录）。 */
    public static List<String> forbiddenOf(String tabCode) {
        return FORBIDDEN.getOrDefault(tabCode == null ? "" : tabCode, List.of());
    }

    /** 不可裁剪字段：超预算时只能分片，不得静默删除。 */
    public static List<String> uncroppableOf(String tabCode) {
        return UNCROPPABLE.getOrDefault(tabCode == null ? "" : tabCode, List.of());
    }

    /** 可裁剪字段：重复事实、低分检索、无关 OCR、类案长篇全文等。 */
    public static List<String> croppableOf(String tabCode) {
        return CROPPABLE.getOrDefault(tabCode == null ? "" : tabCode, DEFAULT_CROPPABLE);
    }

    private static final Map<String, List<String>> FORBIDDEN = Map.of(
            "P06", List.of("ocrBody", "attachmentLedger"),
            "P07", List.of("caseFullText"),
            "P08", List.of("ocrBody", "retrievalFullText", "claimLedgerSummary", "attachmentLedger"),
            "P09", List.of(
                    "caseFullText",
                    "ocrBody",
                    "disputes",
                    "retrievalFullText",
                    "paymentPlan",
                    "claimLedgerSummary",
                    "keyFacts",
                    "claims"),
            "P10", List.of("ocrBody", "attachmentLedger"));
    private static final Map<String, List<String>> UNCROPPABLE = Map.of(
            "P06", List.of("disputes", "keyFacts"),
            "P07", List.of("disputes", "statutes"),
            "P08", List.of(
                    "paymentPlan",
                    "partyVerifyStatus",
                    "criticalFactSources",
                    "verifiedCites",
                    "disputes",
                    "evidenceAnchors"),
            "P09", List.of("attachmentLedger", "partyVerifyStatus", "pendingChecks"),
            "P10", List.of("keyFacts", "disputes", "verifiedConclusions"));
    private static final List<String> DEFAULT_CROPPABLE =
            List.of("duplicateFacts", "lowScoreRetrieval", "irrelevantOcr", "caseFullText", "ocrBody", "retrievalFullText");
    private static final Map<String, List<String>> CROPPABLE = Map.of(
            "P06", DEFAULT_CROPPABLE,
            "P07", DEFAULT_CROPPABLE,
            "P08", DEFAULT_CROPPABLE,
            "P09", DEFAULT_CROPPABLE,
            "P10", DEFAULT_CROPPABLE);

    private static final class Policy implements TabContextPolicy {
        private static final Pattern PHASE_ID = Pattern.compile("(P-\\d+|\\d+\\.\\d+)");

        private final String tabCode;

        private Policy(String tabCode) {
            this.tabCode = tabCode;
        }

        @Override
        public String tabCode() {
            return tabCode;
        }

        @Override
        public CompiledTabContext compile(TabContextInput input) {
            TabContextInput in = input == null ? new TabContextInput("", Map.of()) : input;
            Map<String, String> kept = new LinkedHashMap<>(in.fields());
            List<String> actions = new ArrayList<>();
            Map<String, Integer> lengths = new LinkedHashMap<>();
            in.fields().forEach((key, value) -> lengths.put(key, value == null ? 0 : value.length()));
            for (String forbidden : FORBIDDEN.getOrDefault(tabCode, List.of())) {
                if (kept.remove(forbidden) != null) {
                    actions.add(dropAction(forbidden));
                }
            }
            List<String> shardKeys = new ArrayList<>();
            boolean sharded = false;
            String payload = join(kept);
            if (payload.length() > ContextManifest.TAB_BUDGET_CHARS && kept.containsKey("paymentPlan")) {
                List<String> ids = phaseIds(kept.get("paymentPlan"));
                kept.put("paymentPlan", String.join(",", ids));
                shardKeys.addAll(ids.stream().map(id -> "payment:" + id).toList());
                actions.add("SHARD_PAYMENT_PLAN");
                sharded = true;
                payload = join(kept);
            }
            ContextManifest manifest = new ContextManifest(
                    in.inputRevision(), lengths, actions, payload.length(), sharded);
            return new CompiledTabContext(tabCode, payload, manifest, shardKeys);
        }

        @Override
        public ContextManifest validate(CompiledTabContext compiled) {
            if (compiled == null) {
                throw new IllegalStateException("CONTEXT_BUDGET_EXCEEDED: compiled missing");
            }
            int chars = compiled.manifest() == null ? compiled.payload().length() : compiled.manifest().finalChars();
            boolean sharded = compiled.manifest() != null && compiled.manifest().sharded();
            if (!sharded && chars > ContextManifest.TAB_BUDGET_CHARS) {
                throw new IllegalStateException(
                        "CONTEXT_BUDGET_EXCEEDED: node=" + tabCode + " chars=" + chars
                                + " budget=" + ContextManifest.TAB_BUDGET_CHARS);
            }
            return compiled.manifest();
        }

        private static String join(Map<String, String> fields) {
            StringBuilder out = new StringBuilder();
            fields.forEach((key, value) -> {
                if (value == null || value.isBlank()) {
                    return;
                }
                if (!out.isEmpty()) {
                    out.append('\n');
                }
                out.append(key).append('=').append(value);
            });
            return out.toString();
        }

        private static List<String> phaseIds(String plan) {
            List<String> ids = new ArrayList<>();
            Matcher matcher = PHASE_ID.matcher(plan == null ? "" : plan);
            while (matcher.find()) {
                ids.add(matcher.group());
            }
            return ids;
        }

        private static String dropAction(String field) {
            return "DROP_" + field.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase();
        }
    }
}
