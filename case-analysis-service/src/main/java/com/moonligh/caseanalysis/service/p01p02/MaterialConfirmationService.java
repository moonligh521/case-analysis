package com.moonligh.caseanalysis.service.p01p02;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * P02 文件确认与字段确认。文件确认 ≠ 字段确认 ≠ 事实已证明。
 */
@Service
public class MaterialConfirmationService {

    private final MaterialConfirmationStore store;

    public MaterialConfirmationService() {
        this(new InMemoryMaterialConfirmationStore());
    }

    @Autowired
    public MaterialConfirmationService(MaterialConfirmationStore store) {
        this.store = store == null ? new InMemoryMaterialConfirmationStore() : store;
    }

    public void replaceCandidates(String attachmentId, List<MaterialFieldCandidate> candidates) {
        if (!StringUtils.hasText(attachmentId)) {
            return;
        }
        List<MaterialFieldCandidate> copy = new ArrayList<>();
        if (candidates != null) {
            for (MaterialFieldCandidate c : candidates) {
                if (c != null) {
                    MaterialFieldCandidate next = c.copy();
                    next.setAttachmentId(attachmentId);
                    copy.add(next);
                }
            }
        }
        store.saveCandidates(attachmentId, copy);
    }

    public void replacePageQualities(String attachmentId, List<MaterialPageQuality> qualities) {
        if (!StringUtils.hasText(attachmentId)) {
            return;
        }
        store.savePageQualities(attachmentId, qualities == null ? List.of() : List.copyOf(qualities));
    }

    public List<MaterialFieldCandidate> candidates(String attachmentId) {
        return copyOf(store.loadCandidates(attachmentId));
    }

    public List<MaterialPageQuality> pageQualities(String attachmentId) {
        return store.loadPageQualities(attachmentId);
    }

    public List<MaterialConfirmationAudit> audits(String attachmentId) {
        return store.loadAudits(attachmentId);
    }

    public com.moonligh.caseanalysis.material.MaterialSelection latestSelection(String attachmentId) {
        MaterialConfirmationAudit latest = store.loadAudits(attachmentId).stream()
                .filter(java.util.Objects::nonNull)
                .filter(audit -> "FILE_CONFIRM".equals(audit.action()) || "FILE_EXCLUDE".equals(audit.action()))
                .max(java.util.Comparator
                        .comparing(
                                MaterialConfirmationAudit::operatedAt,
                                java.util.Comparator.nullsFirst(java.time.Instant::compareTo))
                        .thenComparing(
                                MaterialConfirmationAudit::auditId,
                                java.util.Comparator.nullsFirst(String::compareTo)))
                .orElse(null);
        if (latest == null) {
            return com.moonligh.caseanalysis.material.MaterialSelection.related();
        }
        boolean excluded = "FILE_EXCLUDE".equals(latest.action());
        return new com.moonligh.caseanalysis.material.MaterialSelection(
                excluded ? "EXCLUDED" : "RELATED", excluded, latest.materialVersion());
    }

    public MaterialConfirmationSnapshot snapshot(String attachmentId, String materialVersion) {
        FileState state = fileStateFromAudits(attachmentId, materialVersion);
        return buildSnapshot(attachmentId, materialVersion, state.status(), state.excluded());
    }

    public MaterialConfirmationSnapshot confirmFile(
            String attachmentId,
            String materialVersion,
            FileRelevance relevance,
            String reviewerId,
            String confirmedText) {
        boolean excluded = relevance == FileRelevance.EXCLUDED;
        FileState existing = fileStateFromAudits(attachmentId, materialVersion);
        if (existing.status() == FileConfirmStatus.FILE_CONFIRMED && relevance == FileRelevance.RELATED) {
            return buildSnapshot(attachmentId, materialVersion, existing.status(), existing.excluded());
        }
        if (existing.status() == FileConfirmStatus.REJECTED && relevance == FileRelevance.EXCLUDED) {
            return buildSnapshot(attachmentId, materialVersion, existing.status(), existing.excluded());
        }
        FileConfirmStatus fileStatus = excluded ? FileConfirmStatus.REJECTED : FileConfirmStatus.FILE_CONFIRMED;
        if (!excluded) {
            adoptRecognizedFields(attachmentId);
        }
        appendAudit(attachmentId, materialVersion, null, reviewerId,
                excluded ? "FILE_EXCLUDE" : "FILE_CONFIRM",
                null, confirmedText, "文件相关性确认", 1);
        return buildSnapshot(attachmentId, materialVersion, fileStatus, excluded);
    }

    public MaterialFieldCandidate decideField(
            String attachmentId,
            String materialVersion,
            String candidateId,
            FieldConfirmAction action,
            String correctedValue,
            String reason,
            String reviewerId) {
        List<MaterialFieldCandidate> list = new ArrayList<>(store.loadCandidates(attachmentId));
        MaterialFieldCandidate target = list.stream()
                .filter(c -> candidateId != null && candidateId.equals(c.getCandidateId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("字段候选不存在：" + candidateId));
        String version = nullToEmpty(materialVersion);
        String original = target.getNormalizedValue();
        boolean duplicate = store.loadAudits(attachmentId).stream().anyMatch(a ->
                sameVersion(version, a.materialVersion())
                        && candidateId.equals(a.candidateId())
                        && action.name().equals(a.action())
                        && nullToEmpty(reason).equals(nullToEmpty(a.reason()))
                        && (action != FieldConfirmAction.CORRECT_AND_CONFIRM
                                || nullToEmpty(correctedValue).equals(nullToEmpty(a.correctedValue()))));
        if (!duplicate) {
            apply(target, action, correctedValue);
            store.saveCandidates(attachmentId, list);
            appendAudit(attachmentId, version, candidateId, reviewerId, action.name(),
                    original, target.getNormalizedValue(), reason, target.getVersion());
        }
        return target.copy();
    }

    public List<SupportedMaterialFact> confirmMaterialFacts(
            String attachmentId,
            String materialVersion,
            List<String> candidateIds,
            String reviewerId) {
        LinkedHashSet<String> wanted = new LinkedHashSet<>();
        if (candidateIds != null) {
            for (String id : candidateIds) {
                if (StringUtils.hasText(id)) {
                    wanted.add(id);
                }
            }
        }
        List<SupportedMaterialFact> facts = new ArrayList<>();
        for (MaterialFieldCandidate c : store.loadCandidates(attachmentId)) {
            if (c == null || !wanted.contains(c.getCandidateId())) {
                continue;
            }
            if (c.getCandidateStatus() != FieldCandidateStatus.FIELD_CONFIRMED
                    && c.getCandidateStatus() != FieldCandidateStatus.USER_CORRECTED) {
                continue;
            }
            String locator = (c.getFileName() == null ? "" : c.getFileName()) + ":p." + c.getPageNo();
            facts.add(new SupportedMaterialFact(
                    "ms_" + c.getCandidateId(),
                    c.getCandidateId(),
                    c.getFieldType(),
                    c.getNormalizedValue(),
                    c.getQuote(),
                    attachmentId,
                    c.getFileName(),
                    c.getPageNo(),
                    c.getBlockId(),
                    locator,
                    "MATERIAL_SUPPORTED",
                    List.of(c.getCandidateId())));
            String version = nullToEmpty(materialVersion);
            boolean alreadySupported = store.loadAudits(attachmentId).stream().anyMatch(a ->
                    sameVersion(version, a.materialVersion())
                            && c.getCandidateId().equals(a.candidateId())
                            && "FACT_SUPPORT".equals(a.action()));
            if (!alreadySupported) {
                appendAudit(attachmentId, version, c.getCandidateId(), reviewerId,
                        "FACT_SUPPORT", c.getNormalizedValue(), c.getNormalizedValue(),
                        "仅由已确认字段组成材料支持事实", c.getVersion());
            }
        }
        return facts;
    }

    public P01ParseReport buildParseReport(String attachmentId, String fileName, String parseStatus) {
        List<MaterialPageQuality> pages = pageQualities(attachmentId);
        List<MaterialFieldCandidate> fields = MaterialFieldCandidateRanker.rank(candidates(attachmentId));
        PageSummary summary = PageSummary.from(pages);
        double qualityScore = summary.qualityScore();
        int pending = countPendingCritical(fields);
        String readiness = pending > 0 || summary.lowQuality() > 0 || summary.unreadable() > 0
                ? "READY_WITH_RISK" : "READY";
        return new P01ParseReport(
                attachmentId,
                fileName,
                parseStatus == null ? "PARSED" : parseStatus,
                summary,
                qualityScore,
                fields,
                reviewTasks(fields, pages),
                true,
                readiness,
                new QualityScores((int) Math.round(qualityScore * 100), pending == 0 ? 100 : Math.max(40, 90 - pending * 8), pending),
                riskSummary(fields, pages));
    }

    private void adoptRecognizedFields(String attachmentId) {
        List<MaterialFieldCandidate> list = new ArrayList<>(store.loadCandidates(attachmentId));
        boolean changed = false;
        for (MaterialFieldCandidate c : list) {
            if (c == null) {
                continue;
            }
            if (c.getCandidateStatus() != FieldCandidateStatus.CANDIDATE
                    && c.getCandidateStatus() != FieldCandidateStatus.PENDING_VERIFY) {
                continue;
            }
            if (!hasRecognizedValue(c)) {
                continue;
            }
            c.setCandidateStatus(FieldCandidateStatus.FIELD_CONFIRMED);
            changed = true;
        }
        if (changed) {
            store.saveCandidates(attachmentId, list);
        }
    }

    private FileState fileStateFromAudits(String attachmentId, String materialVersion) {
        FileConfirmStatus status = FileConfirmStatus.PARSED;
        boolean excluded = false;
        for (MaterialConfirmationAudit audit : store.loadAudits(attachmentId)) {
            if (audit == null || (materialVersion != null && !materialVersion.equals(audit.materialVersion()))) {
                continue;
            }
            if ("FILE_CONFIRM".equals(audit.action())) {
                status = FileConfirmStatus.FILE_CONFIRMED;
                excluded = false;
            } else if ("FILE_EXCLUDE".equals(audit.action())) {
                status = FileConfirmStatus.REJECTED;
                excluded = true;
            }
        }
        return new FileState(status, excluded);
    }

    private MaterialConfirmationSnapshot buildSnapshot(
            String attachmentId, String materialVersion, FileConfirmStatus fileStatus, boolean excluded) {
        List<MaterialFieldCandidate> fields = MaterialFieldCandidateRanker.rank(candidates(attachmentId));
        List<MaterialPageQuality> pages = pageQualities(attachmentId);
        int pending = countPendingCritical(fields);
        PageSummary summary = PageSummary.from(pages);
        String readiness = excluded || pending > 0 || summary.lowQuality() > 0 || summary.unreadable() > 0
                ? "READY_WITH_RISK" : "READY";
        return new MaterialConfirmationSnapshot(
                attachmentId,
                materialVersion,
                fileStatus,
                excluded,
                true,
                readiness,
                pending,
                false,
                fields,
                pages,
                riskSummary(fields, pages));
    }

    private void apply(MaterialFieldCandidate target, FieldConfirmAction action, String correctedValue) {
        if (target.getAiOriginalValue() == null) {
            target.setAiOriginalValue(target.getRawValue());
        }
        target.setVersion(target.getVersion() + 1);
        switch (action) {
            case CONFIRM -> target.setCandidateStatus(FieldCandidateStatus.FIELD_CONFIRMED);
            case CORRECT_AND_CONFIRM -> {
                target.setCandidateStatus(FieldCandidateStatus.USER_CORRECTED);
                if (StringUtils.hasText(correctedValue)) {
                    target.setNormalizedValue(correctedValue.trim());
                }
            }
            case SKIP -> target.setCandidateStatus(FieldCandidateStatus.PENDING_VERIFY);
            case REJECT -> target.setCandidateStatus(FieldCandidateStatus.REJECTED);
        }
    }

    private void appendAudit(
            String attachmentId,
            String materialVersion,
            String candidateId,
            String reviewerId,
            String action,
            String original,
            String corrected,
            String reason,
            int version) {
        store.appendAudit(new MaterialConfirmationAudit(
                UUID.randomUUID().toString().replace("-", ""),
                attachmentId,
                materialVersion,
                candidateId,
                reviewerId,
                Instant.now(),
                action,
                original,
                corrected,
                reason,
                version));
    }

    private static List<ReviewTaskView> reviewTasks(
            List<MaterialFieldCandidate> fields, List<MaterialPageQuality> pages) {
        List<ReviewTaskView> tasks = new ArrayList<>();
        for (MaterialFieldCandidate c : fields) {
            if (c == null || !isCritical(c)) {
                continue;
            }
            if (c.getCandidateStatus() == FieldCandidateStatus.FIELD_CONFIRMED
                    || c.getCandidateStatus() == FieldCandidateStatus.USER_CORRECTED
                    || c.getCandidateStatus() == FieldCandidateStatus.REJECTED) {
                continue;
            }
            tasks.add(new ReviewTaskView(
                    c.getCandidateId(),
                    c.getPageNo(),
                    c.getFieldType() == null ? null : c.getFieldType().name(),
                    c.getReviewPriority(),
                    c.getCandidateStatus().name(),
                    c.getRawValue(),
                    c.getNormalizedValue(),
                    c.getQuote(),
                    c.getFileName(),
                    c.getRiskTags()));
        }
        for (MaterialPageQuality q : pages) {
            if (q.usability() == PageUsability.READABLE || q.usability() == PageUsability.DUPLICATE) {
                continue;
            }
            tasks.add(new ReviewTaskView(
                    "page-" + q.pageNo(),
                    q.pageNo(),
                    q.usability().name(),
                    q.reviewPriority(),
                    "PENDING",
                    null,
                    null,
                    String.join(",", q.qualityFlags()),
                    null,
                    q.qualityFlags()));
        }
        return tasks;
    }

    private static int countPendingCritical(List<MaterialFieldCandidate> fields) {
        int n = 0;
        for (MaterialFieldCandidate c : fields) {
            if (c != null && isCritical(c) && (c.getCandidateStatus() == FieldCandidateStatus.CANDIDATE
                    || c.getCandidateStatus() == FieldCandidateStatus.PENDING_VERIFY)) {
                n++;
            }
        }
        return n;
    }

    private static boolean isCritical(MaterialFieldCandidate c) {
        return "P0".equals(c.getReviewPriority()) || "P1".equals(c.getReviewPriority());
    }

    private static String riskSummary(List<MaterialFieldCandidate> fields, List<MaterialPageQuality> pages) {
        int pending = countPendingCritical(fields);
        long low = pages.stream().filter(p -> p.usability() != PageUsability.READABLE).count();
        if (pending == 0 && low == 0) {
            return "关键字段可继续分析。";
        }
        return "存在 " + pending + " 个待核关键字段、" + low + " 页质量风险；可继续分析，相关结论将降置信度。";
    }

    private static List<MaterialFieldCandidate> copyOf(List<MaterialFieldCandidate> src) {
        if (src == null) {
            return List.of();
        }
        List<MaterialFieldCandidate> out = new ArrayList<>();
        for (MaterialFieldCandidate c : src) {
            out.add(c.copy());
        }
        return out;
    }

    private static boolean hasRecognizedValue(MaterialFieldCandidate c) {
        if (c.getAbsenceReason() != null) {
            return false;
        }
        return StringUtils.hasText(c.getNormalizedValue()) || StringUtils.hasText(c.getRawValue());
    }

    private static boolean sameVersion(String left, String right) {
        return Objects.equals(nullToEmpty(left), nullToEmpty(right));
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private record FileState(FileConfirmStatus status, boolean excluded) {}

    public record PageSummary(int total, int readable, int lowQuality, int unreadable, int duplicate) {
        static PageSummary from(List<MaterialPageQuality> pages) {
            int total = pages.size();
            int readable = 0;
            int low = 0;
            int unread = 0;
            int dup = 0;
            for (MaterialPageQuality q : pages) {
                switch (q.usability()) {
                    case READABLE -> readable++;
                    case LOW_QUALITY, BLANK -> low++;
                    case UNREADABLE -> unread++;
                    case DUPLICATE -> dup++;
                }
            }
            return new PageSummary(total, readable, low, unread, dup);
        }

        double qualityScore() {
            if (total == 0) {
                return 1.0;
            }
            return (readable + duplicate * 0.5) / total;
        }
    }

    public record QualityScores(int uploadParseScore, int confirmationScore, int pendingCriticalFields) {}

    public record ReviewTaskView(
            String taskId,
            int pageNo,
            String fieldType,
            String priority,
            String status,
            String rawValue,
            String suggestedValue,
            String quote,
            String fileName,
            List<String> riskTags) {}

    public record P01ParseReport(
            String attachmentId,
            String fileName,
            String parseStatus,
            PageSummary pageSummary,
            double qualityScore,
            List<MaterialFieldCandidate> fieldCandidates,
            List<ReviewTaskView> reviewTasks,
            boolean canContinue,
            String analysisReadiness,
            QualityScores quality,
            String riskSummary) {}
}
