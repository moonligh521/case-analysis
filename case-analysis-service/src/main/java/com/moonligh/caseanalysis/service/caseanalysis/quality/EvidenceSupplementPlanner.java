package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.attachment.AttachmentRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * EvidenceSupplementTaskProjector：按类别绑定 factIds / paymentPhases / evidenceIds。
 * 无法绑定时写 unresolvedBindingReason，禁止静默空数组。
 */
@Component
public class EvidenceSupplementPlanner {

    public record PlanResult(int created, int merged, int active) {}

    @Autowired(required = false)
    private EvidenceSupplementMatcher matcher;

    @Autowired(required = false)
    private AttachmentService attachmentService;

    public PlanResult plan(CaseAnalysisSessionDocument doc, CaseOrganizeSnapshot snap) {
        if (doc == null) {
            return new PlanResult(0, 0, 0);
        }
        if (doc.getEvidenceSupplementTasks() == null) {
            doc.setEvidenceSupplementTasks(new ArrayList<>());
        }
        String revision = factRevision(doc);
        supersedeStale(doc, revision);

        Map<String, EvidenceSupplementTask> byKey = new LinkedHashMap<>();
        for (EvidenceSupplementTask t : doc.getEvidenceSupplementTasks()) {
            if (t == null || !"PENDING".equalsIgnoreCase(t.getStatus())) {
                continue;
            }
            byKey.put(taskKey(t.getCategory(), revision), t);
        }

        int created = 0;
        int merged = 0;
        BindingContext ctx = BindingContext.from(doc, snap);
        for (Seed seed : seedsFrom(snap, ctx)) {
            String key = taskKey(seed.category(), revision);
            EvidenceSupplementTask existing = byKey.get(key);
            if (existing == null) {
                EvidenceSupplementTask task = newTask(doc, revision, seed);
                doc.getEvidenceSupplementTasks().add(task);
                byKey.put(key, task);
                created++;
            } else {
                mergeSeed(existing, seed);
                merged++;
            }
        }
        if (matcher != null) {
            matcher.matchAndResolve(doc, buildHints(doc));
        }
        int active = (int) doc.getEvidenceSupplementTasks().stream()
                .filter(t -> t != null && "PENDING".equalsIgnoreCase(t.getStatus()))
                .count();
        return new PlanResult(created, merged, active);
    }

    private List<EvidenceSupplementMatcher.AttachmentHint> buildHints(CaseAnalysisSessionDocument doc) {
        List<EvidenceSupplementMatcher.AttachmentHint> hints = new ArrayList<>();
        if (doc.getAttachmentIds() == null) {
            return hints;
        }
        for (String id : doc.getAttachmentIds()) {
            if (!StringUtils.hasText(id)) {
                continue;
            }
            String name = id;
            if (attachmentService != null) {
                try {
                    name = attachmentService.find(id.trim())
                            .map(AttachmentRecord::getFileName)
                            .orElse(id);
                } catch (RuntimeException ignored) {
                    name = id;
                }
            }
            hints.add(new EvidenceSupplementMatcher.AttachmentHint(id.trim(), name));
        }
        return hints;
    }

    private static void supersedeStale(CaseAnalysisSessionDocument doc, String revision) {
        for (EvidenceSupplementTask t : doc.getEvidenceSupplementTasks()) {
            if (t == null || !"PENDING".equalsIgnoreCase(t.getStatus())) {
                continue;
            }
            if (StringUtils.hasText(t.getFactRevision()) && !revision.equals(t.getFactRevision())) {
                t.setStatus("SUPERSEDED");
                t.setResolvedAt(Instant.now());
            }
        }
    }

    private static EvidenceSupplementTask newTask(
            CaseAnalysisSessionDocument doc, String revision, Seed seed) {
        EvidenceSupplementTask task = new EvidenceSupplementTask();
        task.setTaskId("ev-" + seed.category().toLowerCase(Locale.ROOT) + "-"
                + UUID.randomUUID().toString().substring(0, 8));
        task.setSessionId(doc.getSessionId());
        task.setCategory(seed.category());
        task.setPriority(seed.priority());
        task.setRequiredDocuments(new ArrayList<>(seed.requiredDocuments()));
        task.setAffectedFactIds(new ArrayList<>(seed.affectedFactIds()));
        task.setAffectedPaymentPhases(new ArrayList<>(seed.affectedPaymentPhases()));
        task.setEvidenceIds(new ArrayList<>(seed.evidenceIds()));
        task.setUnresolvedBindingReason(seed.unresolvedBindingReason());
        task.setBlockingNode("P03");
        task.setStatus("PENDING");
        task.setMessage(seed.message());
        task.setDueRule(seed.dueRule());
        task.setFactRevision(revision);
        task.setCreatedAt(Instant.now());
        return task;
    }

    private static void mergeSeed(EvidenceSupplementTask task, Seed seed) {
        unionInto(task.getRequiredDocuments(), seed.requiredDocuments());
        unionInto(task.getAffectedFactIds(), seed.affectedFactIds());
        unionInto(task.getAffectedPaymentPhases(), seed.affectedPaymentPhases());
        unionInto(task.getEvidenceIds(), seed.evidenceIds());
        if (!StringUtils.hasText(task.getUnresolvedBindingReason())
                && StringUtils.hasText(seed.unresolvedBindingReason())) {
            task.setUnresolvedBindingReason(seed.unresolvedBindingReason());
        } else if (!task.getAffectedFactIds().isEmpty() || !task.getEvidenceIds().isEmpty()) {
            // 合并后已有绑定则清除 unresolved
            if (!task.getAffectedFactIds().isEmpty()) {
                task.setUnresolvedBindingReason(null);
            }
        }
        if (StringUtils.hasText(seed.message()) && !StringUtils.hasText(task.getMessage())) {
            task.setMessage(seed.message());
        }
    }

    private static void unionInto(List<String> target, List<String> src) {
        if (target == null || src == null) {
            return;
        }
        for (String s : src) {
            if (StringUtils.hasText(s) && !target.contains(s)) {
                target.add(s);
            }
        }
    }

    private static List<Seed> seedsFrom(CaseOrganizeSnapshot snap, BindingContext ctx) {
        List<Seed> out = new ArrayList<>();
        if (snap == null || snap.getPendingCheckItems() == null) {
            return out;
        }
        boolean party = false;
        boolean acceptance = false;
        boolean payment = false;
        boolean breach = false;
        boolean invoice = false;
        LinkedHashSet<String> partyFacts = new LinkedHashSet<>();
        LinkedHashSet<String> acceptFacts = new LinkedHashSet<>();
        LinkedHashSet<String> paymentFacts = new LinkedHashSet<>();
        LinkedHashSet<String> breachFacts = new LinkedHashSet<>();
        LinkedHashSet<String> invoiceFacts = new LinkedHashSet<>();
        LinkedHashSet<String> checkEvidence = new LinkedHashSet<>();

        for (PendingCheck p : snap.getPendingCheckItems()) {
            if (p == null) {
                continue;
            }
            String topic = join(p.getSemanticTopic(), p.getCategory(), p.getEvidenceTopic(), p.getMessage());
            String upper = topic.toUpperCase(Locale.ROOT);
            String checkId = p.getCheckId();
            collectAnchors(p, checkEvidence);
            if (upper.contains("PARTY") || upper.contains("主体") || upper.contains("IDENTITY")) {
                party = true;
                if (StringUtils.hasText(checkId)) {
                    partyFacts.add(checkId);
                }
            } else if (upper.contains("ACCEPT") || upper.contains("验收") || upper.contains("整改")) {
                acceptance = true;
                if (StringUtils.hasText(checkId)) {
                    acceptFacts.add(checkId);
                }
            } else if (upper.contains("BREACH") || upper.contains("催款") || upper.contains("违约") || upper.contains("逾期")) {
                breach = true;
                if (StringUtils.hasText(checkId)) {
                    breachFacts.add(checkId);
                }
            } else if (upper.contains("INVOICE") || upper.contains("发票") || upper.contains("交付") || upper.contains("签收")) {
                invoice = true;
                if (StringUtils.hasText(checkId)) {
                    invoiceFacts.add(checkId);
                }
            } else if (upper.contains("PAYMENT") || upper.contains("付款") || upper.contains("期款") || upper.contains("结算")) {
                payment = true;
                if (StringUtils.hasText(checkId)) {
                    paymentFacts.add(checkId);
                }
            }
        }

        if (party) {
            out.add(bindSeed(
                    "PARTY_IDENTITY",
                    "P0",
                    List.of("合同签章页", "付款账户户名", "发票抬头", "催款函抬头"),
                    partyFacts,
                    ctx.paymentPhasesInvolvingPayor(),
                    union(ctx.attachmentIds(), checkEvidence),
                    "主体同一性待核：请补齐签章/户名/抬头依据",
                    "人工确认或补证后重跑 P03",
                    "PARTY_IDENTITY"));
        }
        if (acceptance) {
            out.add(bindSeed(
                    "ACCEPTANCE",
                    "P0",
                    List.of("最终验收报告", "验收结论", "整改通知"),
                    acceptFacts,
                    ctx.phasesMatching("验收", "交付", "终验"),
                    union(ctx.attachmentIds(), checkEvidence),
                    "验收关系待核：影响付款条件与质量抗辩",
                    "补齐验收结论后重评付款条件",
                    "ACCEPTANCE"));
        }
        if (payment) {
            out.add(bindSeed(
                    "PAYMENT",
                    "P0",
                    List.of("付款流水", "对账单", "付款申请", "工程款结算"),
                    paymentFacts,
                    ctx.unprovenPhases(),
                    union(ctx.attachmentIds(), checkEvidence),
                    "付款事实待核：影响欠款金额与付款期",
                    "补齐付款凭证后重评",
                    "PAYMENT"));
        }
        if (breach) {
            out.add(bindSeed(
                    "BREACH_DEMAND",
                    "P0",
                    List.of("催款函", "送达凭证", "聊天/邮件记录", "逾期起算事实"),
                    breachFacts.isEmpty() ? List.of("BREACH") : new ArrayList<>(breachFacts),
                    ctx.duePhases(),
                    union(ctx.attachmentIds(), checkEvidence),
                    "催款/违约事实待核：尚需核验付款条件是否成就及催款/逾期事实",
                    "有来源后方可 CONFIRMED BREACH",
                    "BREACH_DEMAND"));
        }
        if (invoice) {
            out.add(bindSeed(
                    "INVOICE_DELIVERY",
                    "P1",
                    List.of("发票", "签收单", "交付清单"),
                    invoiceFacts,
                    ctx.phasesMatching("发票", "开票", "交付"),
                    union(ctx.attachmentIds(), checkEvidence),
                    "发票/交付材料待补：影响履行及付款条件",
                    "补齐后重评履行事实",
                    "INVOICE_DELIVERY"));
        }
        return out;
    }

    private static Seed bindSeed(
            String category,
            String priority,
            List<String> requiredDocs,
            java.util.Collection<String> factIds,
            List<String> phases,
            List<String> evidenceIds,
            String message,
            String dueRule,
            String bindLabel) {
        List<String> facts = factIds.stream().filter(StringUtils::hasText).distinct().toList();
        List<String> ev = evidenceIds.stream().filter(StringUtils::hasText).distinct().toList();
        List<String> ph = phases == null ? List.of() : phases;
        String unresolved = null;
        if (facts.isEmpty() && ev.isEmpty()) {
            unresolved = "无法从 ledger/pendingCheck/附件定位 " + bindLabel + " 的 factId/evidenceId";
        } else if (facts.isEmpty()) {
            unresolved = "仅绑定到 evidenceIds，尚无结构化 factId（" + bindLabel + "）";
        }
        return new Seed(category, priority, requiredDocs, facts, ph, ev, message, dueRule, unresolved);
    }

    private static void collectAnchors(PendingCheck p, LinkedHashSet<String> out) {
        if (p.getAnchors() == null) {
            return;
        }
        for (var a : p.getAnchors()) {
            if (a == null) {
                continue;
            }
            if (StringUtils.hasText(a.getFactId())) {
                out.add(a.getFactId().trim());
            }
            if (StringUtils.hasText(a.getFileId())) {
                String id = a.getFileId().trim();
                if (a.getPageFrom() != null) {
                    out.add(id + ":page/" + a.getPageFrom());
                } else {
                    out.add(id);
                }
            }
        }
    }

    private static List<String> union(List<String> a, java.util.Collection<String> b) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (a != null) {
            out.addAll(a);
        }
        if (b != null) {
            out.addAll(b);
        }
        return new ArrayList<>(out);
    }

    private static String factRevision(CaseAnalysisSessionDocument doc) {
        if (StringUtils.hasText(doc.getRetrievalRunId())) {
            return doc.getRetrievalRunId();
        }
        if (doc.getOrganizeRev() != null) {
            return "org-" + doc.getOrganizeRev();
        }
        return doc.getSessionId() == null ? "rev" : doc.getSessionId();
    }

    private static String taskKey(String category, String revision) {
        return (category == null ? "" : category) + "|" + (revision == null ? "" : revision);
    }

    private static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (StringUtils.hasText(p)) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(p);
            }
        }
        return sb.toString();
    }

    private record Seed(
            String category,
            String priority,
            List<String> requiredDocuments,
            List<String> affectedFactIds,
            List<String> affectedPaymentPhases,
            List<String> evidenceIds,
            String message,
            String dueRule,
            String unresolvedBindingReason) {}

    private record BindingContext(
            List<String> attachmentIds,
            List<ContractPaymentPhase> phases) {

        static BindingContext from(CaseAnalysisSessionDocument doc, CaseOrganizeSnapshot snap) {
            List<String> aids = doc.getAttachmentIds() == null ? List.of() : List.copyOf(doc.getAttachmentIds());
            List<ContractPaymentPhase> phases = snap != null && snap.getPaymentPhases() != null
                    ? snap.getPaymentPhases()
                    : List.of();
            return new BindingContext(aids, phases);
        }

        List<String> paymentPhasesInvolvingPayor() {
            return phaseIds();
        }

        List<String> unprovenPhases() {
            List<String> out = new ArrayList<>();
            int i = 0;
            for (ContractPaymentPhase p : phases) {
                i++;
                if (p == null) {
                    continue;
                }
                String id = phaseId(p, i);
                String status = join(p.getStatus(), p.getConditions(), p.getDueRule());
                if (!StringUtils.hasText(status)
                        || status.contains("待")
                        || status.toUpperCase(Locale.ROOT).contains("PENDING")
                        || status.contains("未")) {
                    out.add(id);
                }
            }
            return out.isEmpty() ? phaseIds() : out;
        }

        List<String> duePhases() {
            return unprovenPhases();
        }

        List<String> phasesMatching(String... tokens) {
            List<String> out = new ArrayList<>();
            int i = 0;
            for (ContractPaymentPhase p : phases) {
                i++;
                if (p == null) {
                    continue;
                }
                String blob = join(p.getPhase(), p.getConditions(), p.getDueRule(), p.getStatus());
                for (String t : tokens) {
                    if (blob.contains(t)) {
                        out.add(phaseId(p, i));
                        break;
                    }
                }
            }
            return out;
        }

        private List<String> phaseIds() {
            List<String> out = new ArrayList<>();
            int i = 0;
            for (ContractPaymentPhase p : phases) {
                i++;
                if (p != null) {
                    out.add(phaseId(p, i));
                }
            }
            return out;
        }

        private static String phaseId(ContractPaymentPhase p, int index) {
            if (StringUtils.hasText(p.getPhase())) {
                return "phase:" + p.getPhase().trim();
            }
            return "phase:" + index;
        }

        private static String join(String... parts) {
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (StringUtils.hasText(p)) {
                    if (!sb.isEmpty()) {
                        sb.append(' ');
                    }
                    sb.append(p);
                }
            }
            return sb.toString();
        }
    }
}
