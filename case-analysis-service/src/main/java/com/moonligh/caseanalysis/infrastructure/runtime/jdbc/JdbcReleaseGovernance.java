package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import com.moonligh.consult.framework.runtime.governance.CapabilityMetrics;
import com.moonligh.consult.framework.runtime.governance.CircuitBreakerThresholds;
import com.moonligh.consult.framework.runtime.governance.CreateBundleCommand;
import com.moonligh.consult.framework.runtime.governance.InMemoryReleaseGovernance;
import com.moonligh.consult.framework.runtime.governance.ReleaseApproval;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundle;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundleRef;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import com.moonligh.consult.framework.runtime.governance.ReleaseIncident;
import com.moonligh.consult.framework.runtime.governance.ReleaseStatus;
import com.moonligh.consult.framework.runtime.governance.RolloutRule;
import com.moonligh.consult.framework.runtime.governance.VersionRef;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * 治理动作的规则错误仍抛给管理端；SQL 失败只告警，不能回灌业务。
 */
public final class JdbcReleaseGovernance implements ReleaseGovernancePort {

    private static final Logger log = LoggerFactory.getLogger(JdbcReleaseGovernance.class);

    private final JdbcTemplate jdbc;
    private final InMemoryReleaseGovernance memory = new InMemoryReleaseGovernance();

    private static final RowMapper<ReleaseBundle> BUNDLE_ROW = (rs, row) -> new ReleaseBundle(
            new ReleaseBundleRef(rs.getString("bundle_id"), rs.getString("bundle_hash"), rs.getString("version")),
            rs.getString("tenant_id"),
            rs.getString("capability_code"),
            decodeComponents(rs.getString("components_json")),
            rs.getString("evaluation_report_ref"),
            rs.getString("evaluation_report_hash"),
            parseStatus(rs.getString("status")),
            rs.getTimestamp("effective_at") == null ? null : rs.getTimestamp("effective_at").toInstant());

    public JdbcReleaseGovernance(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        hydrate();
    }

    @Override
    public ReleaseBundle create(CreateBundleCommand command) {
        ReleaseBundle bundle = memory.create(command);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public ReleaseBundle submitForReview(String bundleId) {
        ReleaseBundle bundle = memory.submitForReview(bundleId);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public ReleaseApproval approve(String bundleId, String reviewer, String reportHash, String reason) {
        ReleaseApproval approval = memory.approve(bundleId, reviewer, reportHash, reason);
        persistApproval(approval, memory.findById(bundleId).orElseThrow().tenantId());
        memory.findById(bundleId).ifPresent(this::persistBundle);
        return approval;
    }

    @Override
    public ReleaseBundle reject(String bundleId, String reviewer, String reason) {
        ReleaseBundle bundle = memory.reject(bundleId, reviewer, reason);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public ReleaseBundle startCanary(String bundleId, RolloutRule rule) {
        ReleaseBundle bundle = memory.startCanary(bundleId, rule);
        persistBundle(bundle);
        if (rule != null) {
            persistRollout(rule, bundle.tenantId());
        }
        return bundle;
    }

    @Override
    public ReleaseBundle publish(String bundleId) {
        ReleaseBundle bundle = memory.publish(bundleId);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public ReleaseBundle suspend(String bundleId, String reason) {
        ReleaseBundle bundle = memory.suspend(bundleId, reason);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public ReleaseBundle rollback(String bundleId) {
        ReleaseBundle bundle = memory.rollback(bundleId);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public ReleaseBundle retire(String bundleId) {
        ReleaseBundle bundle = memory.retire(bundleId);
        persistBundle(bundle);
        return bundle;
    }

    @Override
    public Optional<ReleaseBundle> findById(String bundleId) {
        Optional<ReleaseBundle> found = memory.findById(bundleId);
        if (found.isPresent() || jdbc == null || !hasText(bundleId)) {
            return found;
        }
        try {
            List<ReleaseBundle> rows =
                    jdbc.query("SELECT * FROM legal_ai_release_bundle WHERE bundle_id=?", BUNDLE_ROW, bundleId);
            if (!rows.isEmpty()) {
                memory.restoreBundle(rows.get(0));
                return Optional.of(rows.get(0));
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance find failed: {}", observationFailure.getMessage());
        }
        return Optional.empty();
    }

    @Override
    public Optional<ReleaseBundleRef> freezeForRun(String runId, String tenantId, String capabilityCode) {
        restoreFrozenFromRun(runId);
        try {
            return memory.freezeForRun(runId, tenantId, capabilityCode);
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance freeze failed: {}", observationFailure.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public boolean allowsNewRun(String tenantId, String capabilityCode) {
        try {
            return memory.allowsNewRun(tenantId, capabilityCode);
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance allow check failed: {}", observationFailure.getMessage());
            return true;
        }
    }

    @Override
    public Optional<ReleaseIncident> trip(CapabilityMetrics metrics, CircuitBreakerThresholds thresholds) {
        Optional<ReleaseIncident> incident = memory.trip(metrics, thresholds);
        incident.ifPresent(item -> {
            memory.findById(item.bundleId()).ifPresent(this::persistBundle);
            persistIncident(item);
        });
        return incident;
    }

    @Override
    public List<ReleaseApproval> approvals(String bundleId) {
        return memory.approvals(bundleId);
    }

    private void hydrate() {
        if (jdbc == null) {
            return;
        }
        try {
            jdbc.query("SELECT * FROM legal_ai_release_bundle", BUNDLE_ROW).forEach(memory::restoreBundle);
            jdbc.query(
                    "SELECT * FROM legal_ai_release_approval",
                    (rs, row) -> new ReleaseApproval(
                            rs.getString("approval_id"),
                            rs.getString("bundle_id"),
                            rs.getString("decision"),
                            rs.getString("reviewer"),
                            rs.getString("reason"),
                            rs.getString("report_hash")))
                    .forEach(memory::restoreApproval);
            jdbc.query("SELECT * FROM legal_ai_rollout_rule", (rs, row) -> new RolloutRule(
                            rs.getString("rule_id"),
                            rs.getString("bundle_id"),
                            rs.getString("capability_code"),
                            rs.getObject("percent") == null ? null : rs.getInt("percent"),
                            decodeWhitelist(rs.getString("whitelist_json")),
                            rs.getString("status")))
                    .forEach(memory::restoreRollout);
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance hydrate failed: {}", observationFailure.getMessage());
        }
    }

    private void restoreFrozenFromRun(String runId) {
        if (jdbc == null || !hasText(runId)) {
            return;
        }
        try {
            List<String> ids = jdbc.query(
                    "SELECT release_bundle_id FROM legal_ai_execution_run WHERE run_id=?",
                    (rs, row) -> rs.getString(1),
                    runId);
            if (!ids.isEmpty() && hasText(ids.get(0))) {
                memory.restoreFrozenRun(runId, ids.get(0));
            }
        } catch (RuntimeException ignored) {
            // 冻结查询失败时仍走内存映射，不得阻断业务。
        }
    }

    private void persistBundle(ReleaseBundle bundle) {
        if (jdbc == null || bundle == null || bundle.ref() == null) {
            return;
        }
        try {
            Timestamp now = Timestamp.from(Instant.now());
            Timestamp effective =
                    bundle.effectiveAt() == null ? now : Timestamp.from(bundle.effectiveAt());
            int updated = jdbc.update(
                    """
                    UPDATE legal_ai_release_bundle
                       SET tenant_id=?, capability_code=?, bundle_hash=?, version=?, status=?,
                           components_json=?, evaluation_report_ref=?, evaluation_report_hash=?,
                           effective_at=?, update_dt=?
                     WHERE bundle_id=?
                    """,
                    bundle.tenantId(),
                    bundle.capabilityCode(),
                    bundle.ref().bundleHash(),
                    bundle.ref().version(),
                    bundle.status().name(),
                    encodeComponents(bundle.components()),
                    bundle.evaluationReportRef(),
                    bundle.evaluationReportHash(),
                    effective,
                    now,
                    bundle.ref().bundleId());
            if (updated == 0) {
                jdbc.update(
                        """
                        INSERT INTO legal_ai_release_bundle
                          (bundle_id, tenant_id, capability_code, bundle_hash, version, status,
                           components_json, evaluation_report_ref, evaluation_report_hash, effective_at,
                           create_dt, update_dt)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                        """,
                        bundle.ref().bundleId(),
                        bundle.tenantId(),
                        bundle.capabilityCode(),
                        bundle.ref().bundleHash(),
                        bundle.ref().version(),
                        bundle.status().name(),
                        encodeComponents(bundle.components()),
                        bundle.evaluationReportRef(),
                        bundle.evaluationReportHash(),
                        effective,
                        now,
                        now);
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance bundle persist failed: {}", observationFailure.getMessage());
        }
    }

    private void persistApproval(ReleaseApproval approval, String tenantId) {
        if (jdbc == null || approval == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_ai_release_approval
                      (approval_id, bundle_id, tenant_id, decision, reviewer, reason, report_hash, create_dt)
                    VALUES (?,?,?,?,?,?,?,?)
                    """,
                    approval.approvalId(),
                    approval.bundleId(),
                    tenantId == null ? "demo-tenant" : tenantId,
                    approval.decision(),
                    approval.reviewer(),
                    approval.reason(),
                    approval.reportHash(),
                    Timestamp.from(Instant.now()));
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance approval persist failed: {}", observationFailure.getMessage());
        }
    }

    private void persistRollout(RolloutRule rule, String tenantId) {
        if (jdbc == null || rule == null) {
            return;
        }
        try {
            Timestamp now = Timestamp.from(Instant.now());
            int updated = jdbc.update(
                    """
                    UPDATE legal_ai_rollout_rule
                       SET bundle_id=?, tenant_id=?, capability_code=?, percent=?, whitelist_json=?, status=?, update_dt=?
                     WHERE rule_id=?
                    """,
                    rule.bundleId(),
                    tenantId,
                    rule.capabilityCode(),
                    rule.percent(),
                    encodeWhitelist(rule.whitelist()),
                    rule.status() == null ? "ACTIVE" : rule.status(),
                    now,
                    rule.ruleId());
            if (updated == 0) {
                jdbc.update(
                        """
                        INSERT INTO legal_ai_rollout_rule
                          (rule_id, bundle_id, tenant_id, capability_code, percent, whitelist_json, status,
                           create_dt, update_dt)
                        VALUES (?,?,?,?,?,?,?,?,?)
                        """,
                        rule.ruleId() == null ? bundleFallback(rule.bundleId()) : rule.ruleId(),
                        rule.bundleId(),
                        tenantId,
                        rule.capabilityCode(),
                        rule.percent(),
                        encodeWhitelist(rule.whitelist()),
                        rule.status() == null ? "ACTIVE" : rule.status(),
                        now,
                        now);
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance rollout persist failed: {}", observationFailure.getMessage());
        }
    }

    private void persistIncident(ReleaseIncident incident) {
        if (jdbc == null || incident == null) {
            return;
        }
        try {
            String tenant = memory.findById(incident.bundleId()).map(ReleaseBundle::tenantId).orElse("demo-tenant");
            jdbc.update(
                    """
                    INSERT INTO legal_ai_release_incident
                      (incident_id, bundle_id, tenant_id, capability_code, metric_code, threshold_json, status, reason, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """,
                    incident.incidentId(),
                    incident.bundleId(),
                    tenant,
                    incident.capabilityCode(),
                    incident.metricCode(),
                    "{}",
                    incident.status(),
                    incident.reason(),
                    Timestamp.from(Instant.now()));
        } catch (RuntimeException observationFailure) {
            log.warn("platform governance incident persist failed: {}", observationFailure.getMessage());
        }
    }

    private static ReleaseStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return ReleaseStatus.DRAFT;
        }
        return ReleaseStatus.valueOf(status);
    }

    private static String encodeComponents(Map<String, VersionRef> components) {
        if (components == null || components.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (var entry : components.entrySet()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            VersionRef ref = entry.getValue();
            sb.append(nullToEmpty(entry.getKey()))
                    .append('\t')
                    .append(ref == null ? "" : nullToEmpty(ref.version()))
                    .append('\t')
                    .append(ref == null ? "" : nullToEmpty(ref.hash()));
        }
        return sb.toString();
    }

    private static Map<String, VersionRef> decodeComponents(String raw) {
        if (!hasText(raw)) {
            return Map.of();
        }
        Map<String, VersionRef> map = new LinkedHashMap<>();
        for (String line : raw.split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length >= 1 && hasText(parts[0])) {
                String version = parts.length > 1 ? parts[1] : "";
                String hash = parts.length > 2 ? parts[2] : "";
                map.put(parts[0], new VersionRef(parts[0], version, hash));
            }
        }
        return map;
    }

    private static String encodeWhitelist(Set<String> whitelist) {
        if (whitelist == null || whitelist.isEmpty()) {
            return "";
        }
        return String.join(",", whitelist);
    }

    private static Set<String> decodeWhitelist(String raw) {
        if (!hasText(raw)) {
            return Set.of();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String item : raw.split(",")) {
            if (hasText(item)) {
                set.add(item.trim());
            }
        }
        return set;
    }

    private static String bundleFallback(String bundleId) {
        return bundleId == null ? "rule" : "rule-" + bundleId;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
