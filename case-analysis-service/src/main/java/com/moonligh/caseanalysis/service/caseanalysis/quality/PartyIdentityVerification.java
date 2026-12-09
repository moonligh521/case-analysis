package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 主体同一性核验：idempotencyKey upsert，禁止碎片名与模糊合并。
 */
@Component
public class PartyIdentityVerification {

    private static final Pattern CLAUSE_NOISE = Pattern.compile(
            "有权|人民法院|提出异议|承担全部|监督乙方|不符合合同|拒付不符合|审计监察|所在地");

    public record VerificationResult(
            List<String> pendingNames,
            List<PartyResolution> resolutions,
            List<PartyIdentityVerificationTask> tasks,
            int createdTaskCount,
            int mergedTaskCount,
            int activeTaskCount) {}

    public VerificationResult verifyAndPersist(
            CaseAnalysisSessionDocument doc,
            CaseOrganizeSnapshot organize,
            List<String> conflictNames) {
        return verifyAndPersist(doc, organize, conflictNames, List.of(), List.of());
    }

    public VerificationResult verifyAndPersist(
            CaseAnalysisSessionDocument doc,
            CaseOrganizeSnapshot organize,
            List<String> conflictNames,
            List<String> evidenceIds,
            List<String> factIds) {
        if (doc == null) {
            return new VerificationResult(List.of(), List.of(), List.of(), 0, 0, 0);
        }
        if (doc.getPartyResolutions() == null) {
            doc.setPartyResolutions(new ArrayList<>());
        }
        if (doc.getPartyIdentityTasks() == null) {
            doc.setPartyIdentityTasks(new ArrayList<>());
        }

        String revision = factRevision(doc);
        supersedeStaleTasks(doc, revision);

        List<String> knownParties = knownPartyNames(organize);
        Map<String, Conflict> conflicts = new LinkedHashMap<>();
        List<String> sharedEvidence = evidenceIds == null ? List.of() : evidenceIds;
        List<String> sharedFacts = factIds == null ? List.of() : factIds;
        for (String raw : conflictNames == null ? List.<String>of() : conflictNames) {
            Conflict c = toConflict(doc.getSessionId(), revision, raw, knownParties, sharedEvidence, sharedFacts);
            if (c == null) {
                continue;
            }
            conflicts.merge(c.idempotencyKey(), c, Conflict::merge);
        }
        if (conflicts.isEmpty()) {
            return new VerificationResult(List.of(), List.of(), List.of(), 0, 0, activeCount(doc));
        }

        Map<String, PartyIdentityVerificationTask> activeByKey = indexActive(doc);
        Set<String> resolvedKeys = resolvedIdempotencyKeys(doc, revision);
        Set<String> resolvedCandidates = resolvedNormalizedCandidates(doc);
        int created = 0;
        int merged = 0;
        List<PartyResolution> createdResolutions = new ArrayList<>();
        List<PartyIdentityVerificationTask> touched = new ArrayList<>();
        List<String> pendingNames = new ArrayList<>();

        for (Conflict conflict : conflicts.values()) {
            // 人工结论跨 revision 仍有效：同规范化候选不得反复建 PENDING
            if (resolvedCandidates.contains(conflict.normalizedCandidate())) {
                continue;
            }
            if (resolvedKeys.contains(conflict.idempotencyKey())) {
                continue;
            }
            PartyIdentityVerificationTask existing = activeByKey.get(conflict.idempotencyKey());
            if (existing != null) {
                mergeIntoTask(existing, conflict);
                merged++;
                touched.add(existing);
            } else {
                PartyIdentityVerificationTask task = newPendingTask(doc, revision, conflict);
                doc.getPartyIdentityTasks().add(task);
                activeByKey.put(conflict.idempotencyKey(), task);
                created++;
                touched.add(task);
                PartyResolution pr = ensureResolution(doc, conflict);
                if (pr != null) {
                    createdResolutions.add(pr);
                }
            }
            pendingNames.add(conflict.candidate());
        }

        if (organize != null && !pendingNames.isEmpty()) {
            ensurePendingCheck(organize, pendingNames, true);
        } else if (organize != null) {
            clearPartyPendingChecks(organize);
        }
        return new VerificationResult(
                pendingNames, createdResolutions, touched, created, merged, activeCount(doc));
    }

    public PartyIdentityVerificationTask resolve(
            CaseAnalysisSessionDocument doc,
            String taskId,
            String action,
            String operator,
            String reason,
            List<String> evidenceIds) {
        if (doc == null || !StringUtils.hasText(taskId)) {
            throw new IllegalArgumentException("taskId 不能为空");
        }
        PartyIdentityVerificationTask task = findTask(doc, taskId);
        if (task == null) {
            throw new IllegalArgumentException("主体核验任务不存在: " + taskId);
        }
        String act = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        switch (act) {
            case "VERIFY_SAME" -> {
                task.setStatus(PartyVerificationStatus.VERIFIED_SAME);
                applyVerifiedSame(doc, task);
            }
            case "VERIFY_DIFFERENT" -> {
                task.setStatus(PartyVerificationStatus.VERIFIED_DIFFERENT);
                markResolutionStatus(doc, task, "VERIFIED_DIFFERENT");
            }
            case "NOT_RELATED", "NOT_REQUIRED" -> {
                task.setStatus(PartyVerificationStatus.NOT_REQUIRED);
                markResolutionStatus(doc, task, "NOT_REQUIRED");
            }
            case "REQUEST_EVIDENCE" -> {
                task.setStatus(PartyVerificationStatus.PENDING_MANUAL);
                task.setDecisionReason(StringUtils.hasText(reason) ? reason : "REQUEST_EVIDENCE");
                appendEvidence(task, evidenceIds);
                task.setResolvedBy(operator);
                task.setUpdatedAt(Instant.now());
                return task;
            }
            default -> throw new IllegalArgumentException("不支持的主体核验动作: " + action);
        }
        task.setDecisionReason(reason);
        task.setResolvedBy(operator);
        task.setResolvedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        appendEvidence(task, evidenceIds);
        return task;
    }

    static boolean impactsCriticalFacts(List<String> conflictNames) {
        return conflictNames != null && !conflictNames.isEmpty();
    }

    static boolean isPlausiblePartyName(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String t = raw.trim();
        if (t.length() < 2 || t.length() > 40) {
            return false;
        }
        if (CLAUSE_NOISE.matcher(t).find()) {
            return false;
        }
        return t.chars().anyMatch(Character::isLetter);
    }

    private static Conflict toConflict(
            String sessionId,
            String revision,
            String raw,
            List<String> knownParties,
            List<String> evidenceIds,
            List<String> factIds) {
        if (!isPlausiblePartyName(raw)) {
            return null;
        }
        String candidate = PartyIdentityKeyNormalizer.displayClean(raw);
        String norm = PartyIdentityKeyNormalizer.normalize(candidate);
        if (!StringUtils.hasText(norm)) {
            return null;
        }
        // 禁止包含式模糊匹配：仅精确规范化键相等才绑定 knownParty
        String known = exactKnown(norm, knownParties);
        String knownNorm = PartyIdentityKeyNormalizer.normalize(known);
        String role = inferRole(candidate, known, knownParties);
        String key = PartyIdentityKeyNormalizer.idempotencyKey(
                sessionId, revision, norm, knownNorm, role);
        return new Conflict(
                key,
                candidate,
                norm,
                known,
                knownNorm,
                role,
                new ArrayList<>(evidenceIds),
                new ArrayList<>(factIds));
    }

    private static String exactKnown(String normalizedCandidate, List<String> knownParties) {
        for (String known : knownParties) {
            if (normalizedCandidate.equals(PartyIdentityKeyNormalizer.normalize(known))) {
                return known;
            }
        }
        return "";
    }

    private static String inferRole(String candidate, String known, List<String> knownParties) {
        if (!StringUtils.hasText(known) || knownParties.isEmpty()) {
            return "UNKNOWN";
        }
        if (knownParties.size() >= 1 && known.equals(knownParties.get(0))) {
            return "PLAINTIFF";
        }
        if (knownParties.size() >= 2 && known.equals(knownParties.get(1))) {
            return "DEFENDANT";
        }
        return "UNKNOWN";
    }

    private static List<String> knownPartyNames(CaseOrganizeSnapshot organize) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (organize != null) {
            if (organize.getPlaintiffs() != null) {
                out.addAll(organize.getPlaintiffs());
            }
            if (organize.getDefendants() != null) {
                out.addAll(organize.getDefendants());
            }
        }
        return out.stream().filter(StringUtils::hasText).map(String::trim).toList();
    }

    private static void supersedeStaleTasks(CaseAnalysisSessionDocument doc, String revision) {
        for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
            if (t == null || t.getStatus() != PartyVerificationStatus.PENDING_MANUAL) {
                continue;
            }
            if (StringUtils.hasText(t.getFactRevision()) && !revision.equals(t.getFactRevision())) {
                t.setStatus(PartyVerificationStatus.SUPERSEDED);
                t.setDecisionReason("SUPERSEDED_BY_REVISION:" + revision);
                t.setResolvedAt(Instant.now());
                t.setUpdatedAt(Instant.now());
            }
        }
    }

    private static Map<String, PartyIdentityVerificationTask> indexActive(CaseAnalysisSessionDocument doc) {
        Map<String, PartyIdentityVerificationTask> map = new LinkedHashMap<>();
        for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
            if (t == null || t.getStatus() != PartyVerificationStatus.PENDING_MANUAL) {
                continue;
            }
            String key = StringUtils.hasText(t.getIdempotencyKey()) ? t.getIdempotencyKey() : t.getTaskKey();
            if (StringUtils.hasText(key)) {
                map.putIfAbsent(key, t);
            }
        }
        return map;
    }

    private static Set<String> resolvedIdempotencyKeys(CaseAnalysisSessionDocument doc, String revision) {
        Set<String> out = new LinkedHashSet<>();
        for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
            if (t == null || t.getStatus() == null || t.getStatus() == PartyVerificationStatus.PENDING_MANUAL) {
                continue;
            }
            if (t.getStatus() == PartyVerificationStatus.SUPERSEDED) {
                continue;
            }
            if (StringUtils.hasText(t.getFactRevision()) && !revision.equals(t.getFactRevision())) {
                continue;
            }
            if (StringUtils.hasText(t.getIdempotencyKey())) {
                out.add(t.getIdempotencyKey());
            }
        }
        return out;
    }

    /** 跨 revision：已人工结案的规范化候选名。 */
    private static Set<String> resolvedNormalizedCandidates(CaseAnalysisSessionDocument doc) {
        Set<String> out = new LinkedHashSet<>();
        if (doc.getPartyIdentityTasks() == null) {
            return out;
        }
        for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
            if (t == null || t.getStatus() == null) {
                continue;
            }
            if (t.getStatus() != PartyVerificationStatus.VERIFIED_SAME
                    && t.getStatus() != PartyVerificationStatus.VERIFIED_DIFFERENT
                    && t.getStatus() != PartyVerificationStatus.NOT_REQUIRED) {
                continue;
            }
            String norm = StringUtils.hasText(t.getNormalizedCandidateName())
                    ? t.getNormalizedCandidateName()
                    : PartyIdentityKeyNormalizer.normalize(t.getCandidateName());
            if (StringUtils.hasText(norm)) {
                out.add(norm);
            }
        }
        return out;
    }

    private static PartyIdentityVerificationTask newPendingTask(
            CaseAnalysisSessionDocument doc, String revision, Conflict conflict) {
        PartyIdentityVerificationTask task = new PartyIdentityVerificationTask();
        task.setTaskId("party-verify-" + UUID.randomUUID().toString().substring(0, 8));
        task.setTaskKey(conflict.idempotencyKey());
        task.setIdempotencyKey(conflict.idempotencyKey());
        task.setSessionId(doc.getSessionId());
        task.setFactRevision(revision);
        task.setCandidateName(conflict.candidate());
        task.setNormalizedCandidateName(conflict.normalizedCandidate());
        task.setKnownPartyName(conflict.knownParty());
        task.setNormalizedKnownPartyName(conflict.normalizedKnown());
        task.setRole(conflict.role());
        task.setPartyRole(conflict.role());
        task.setSourceIds(new ArrayList<>(conflict.evidenceIds()));
        task.setEvidenceIds(new ArrayList<>(conflict.evidenceIds()));
        task.setFactIds(new ArrayList<>(conflict.factIds()));
        task.setStatus(PartyVerificationStatus.PENDING_MANUAL);
        task.setImpactsCriticalFacts(true);
        task.setCreatedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        return task;
    }

    private static void mergeIntoTask(PartyIdentityVerificationTask task, Conflict conflict) {
        appendEvidence(task, conflict.evidenceIds());
        if (task.getFactIds() == null) {
            task.setFactIds(new ArrayList<>());
        }
        for (String f : conflict.factIds()) {
            if (StringUtils.hasText(f) && !task.getFactIds().contains(f)) {
                task.getFactIds().add(f);
            }
        }
        task.setImpactsCriticalFacts(true);
        task.setUpdatedAt(Instant.now());
    }

    private static void appendEvidence(PartyIdentityVerificationTask task, List<String> evidenceIds) {
        if (evidenceIds == null) {
            return;
        }
        if (task.getEvidenceIds() == null) {
            task.setEvidenceIds(new ArrayList<>());
        }
        if (task.getSourceIds() == null) {
            task.setSourceIds(new ArrayList<>());
        }
        for (String id : evidenceIds) {
            if (!StringUtils.hasText(id)) {
                continue;
            }
            if (!task.getEvidenceIds().contains(id)) {
                task.getEvidenceIds().add(id);
            }
            if (!task.getSourceIds().contains(id)) {
                task.getSourceIds().add(id);
            }
        }
    }

    private static PartyResolution ensureResolution(CaseAnalysisSessionDocument doc, Conflict conflict) {
        for (PartyResolution pr : doc.getPartyResolutions()) {
            if (pr == null) {
                continue;
            }
            String n = PartyIdentityKeyNormalizer.normalize(pr.getCanonicalName());
            if (conflict.normalizedCandidate().equals(n)) {
                return null;
            }
        }
        PartyResolution pr = new PartyResolution();
        pr.setPartyId("party-pending-" + UUID.randomUUID().toString().substring(0, 8));
        pr.setCanonicalName(conflict.candidate());
        pr.setStatus("PENDING_VERIFY");
        pr.setRelation("UNKNOWN");
        pr.setAliases(new ArrayList<>(List.of(conflict.candidate())));
        pr.setEvidenceIds(new ArrayList<>(conflict.evidenceIds()));
        doc.getPartyResolutions().add(pr);
        return pr;
    }

    private static void applyVerifiedSame(CaseAnalysisSessionDocument doc, PartyIdentityVerificationTask task) {
        if (doc.getPartyResolutions() == null) {
            doc.setPartyResolutions(new ArrayList<>());
        }
        String candidate = task.getCandidateName();
        String known = task.getKnownPartyName();
        String candNorm = StringUtils.hasText(task.getNormalizedCandidateName())
                ? task.getNormalizedCandidateName()
                : PartyIdentityKeyNormalizer.normalize(candidate);
        // 先关闭同名 PENDING_VERIFY（含 known 为空的 OCR 碎片名）
        for (PartyResolution pr : doc.getPartyResolutions()) {
            if (pr == null) {
                continue;
            }
            String canonNorm = PartyIdentityKeyNormalizer.normalize(pr.getCanonicalName());
            boolean hit = (StringUtils.hasText(candNorm) && candNorm.equals(canonNorm))
                    || (StringUtils.hasText(candidate) && candidate.equals(pr.getCanonicalName()))
                    || (pr.getAliases() != null && pr.getAliases().contains(candidate))
                    || (StringUtils.hasText(known)
                            && (known.equals(pr.getCanonicalName())
                                    || (pr.getAliases() != null && pr.getAliases().contains(known))));
            if (!hit) {
                continue;
            }
            if (pr.getAliases() == null) {
                pr.setAliases(new ArrayList<>());
            }
            if (StringUtils.hasText(candidate) && !pr.getAliases().contains(candidate)) {
                pr.getAliases().add(candidate);
            }
            if (StringUtils.hasText(known) && !known.equals(pr.getCanonicalName()) && !pr.getAliases().contains(known)) {
                pr.getAliases().add(known);
            }
            pr.setStatus("PROVEN");
            pr.setRelation(StringUtils.hasText(known) ? "CONTRACT_PARTY" : "VERIFIED_PARTY");
            return;
        }
        PartyResolution pr = new PartyResolution();
        pr.setPartyId("party-" + UUID.randomUUID().toString().substring(0, 8));
        pr.setCanonicalName(StringUtils.hasText(known) ? known : candidate);
        pr.setStatus("PROVEN");
        pr.setRelation(StringUtils.hasText(known) ? "CONTRACT_PARTY" : "VERIFIED_PARTY");
        List<String> aliases = new ArrayList<>();
        if (StringUtils.hasText(candidate)) {
            aliases.add(candidate);
        }
        pr.setAliases(aliases);
        pr.setEvidenceIds(task.getEvidenceIds() == null ? new ArrayList<>() : new ArrayList<>(task.getEvidenceIds()));
        doc.getPartyResolutions().add(pr);
    }

    private static void markResolutionStatus(
            CaseAnalysisSessionDocument doc, PartyIdentityVerificationTask task, String status) {
        if (doc.getPartyResolutions() == null || task == null) {
            return;
        }
        String candNorm = StringUtils.hasText(task.getNormalizedCandidateName())
                ? task.getNormalizedCandidateName()
                : PartyIdentityKeyNormalizer.normalize(task.getCandidateName());
        for (PartyResolution pr : doc.getPartyResolutions()) {
            if (pr == null) {
                continue;
            }
            String canonNorm = PartyIdentityKeyNormalizer.normalize(pr.getCanonicalName());
            if ((StringUtils.hasText(candNorm) && candNorm.equals(canonNorm))
                    || (task.getCandidateName() != null && task.getCandidateName().equals(pr.getCanonicalName()))) {
                pr.setStatus(status);
            }
        }
    }

    private static PartyIdentityVerificationTask findTask(CaseAnalysisSessionDocument doc, String taskId) {
        if (doc.getPartyIdentityTasks() == null) {
            return null;
        }
        for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
            if (t != null && taskId.equals(t.getTaskId())) {
                return t;
            }
        }
        return null;
    }

    private static int activeCount(CaseAnalysisSessionDocument doc) {
        if (doc.getPartyIdentityTasks() == null) {
            return 0;
        }
        int n = 0;
        for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
            if (t != null && t.getStatus() == PartyVerificationStatus.PENDING_MANUAL) {
                n++;
            }
        }
        return n;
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

    private static void ensurePendingCheck(
            CaseOrganizeSnapshot organize, List<String> conflicts, boolean impactsCritical) {
        if (organize.getPendingCheckItems() == null) {
            organize.setPendingCheckItems(new ArrayList<>());
        }
        String message = "主体同一性待核：「" + String.join("、", conflicts) + "」与案情当事人是否为同一主体"
                + (impactsCritical ? "（影响付款/催款/回款，需人工确认后再启动下游）" : "");
        boolean exists = organize.getPendingCheckItems().stream()
                .anyMatch(p -> p != null && p.getMessage() != null && p.getMessage().startsWith("主体同一性待核"));
        if (exists) {
            for (PendingCheck p : organize.getPendingCheckItems()) {
                if (p != null && p.getMessage() != null && p.getMessage().startsWith("主体同一性待核")) {
                    p.setMessage(message);
                }
            }
            return;
        }
        PendingCheck check = new PendingCheck();
        check.setCheckId("PARTY_IDENTITY:" + conflicts.get(0));
        check.setMessage(message);
        check.setCategory("IDENTITY");
        check.setSemanticTopic("PARTY_IDENTITY");
        check.setEvidenceTopic("主体同一性");
        check.setKind("USER_INPUT_REQUIRED");
        check.setPriority("P0");
        check.setStatus("PENDING");
        check.setProducer("PartyIdentityVerification");
        check.setUserActionRequired(true);
        organize.getPendingCheckItems().add(check);
        PendingCheckMerger.normalizeSnapshot(organize);
    }

    private static void clearPartyPendingChecks(CaseOrganizeSnapshot organize) {
        if (organize == null || organize.getPendingCheckItems() == null) {
            return;
        }
        organize.getPendingCheckItems().removeIf(p -> p != null
                && ("PARTY_IDENTITY".equalsIgnoreCase(p.getSemanticTopic())
                        || (p.getMessage() != null && p.getMessage().contains("主体同一性"))));
        PendingCheckMerger.normalizeSnapshot(organize);
    }

    private record Conflict(
            String idempotencyKey,
            String candidate,
            String normalizedCandidate,
            String knownParty,
            String normalizedKnown,
            String role,
            List<String> evidenceIds,
            List<String> factIds) {
        Conflict merge(Conflict other) {
            LinkedHashSet<String> sources = new LinkedHashSet<>(evidenceIds);
            sources.addAll(other.evidenceIds);
            LinkedHashSet<String> facts = new LinkedHashSet<>(factIds);
            facts.addAll(other.factIds);
            return new Conflict(
                    idempotencyKey,
                    candidate,
                    normalizedCandidate,
                    knownParty,
                    normalizedKnown,
                    role,
                    new ArrayList<>(sources),
                    new ArrayList<>(facts));
        }
    }
}
