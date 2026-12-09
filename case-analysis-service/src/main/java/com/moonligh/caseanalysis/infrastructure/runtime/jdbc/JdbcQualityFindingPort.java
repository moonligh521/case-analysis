package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.quality.FindingSeverity;
import com.moonligh.consult.framework.runtime.quality.QualityFinding;
import com.moonligh.consult.framework.runtime.quality.QualityFindingPort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcQualityFindingPort implements QualityFindingPort {

    private static final Logger log = LoggerFactory.getLogger(JdbcQualityFindingPort.class);

    private final JdbcTemplate jdbc;

    public JdbcQualityFindingPort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(String runId, AggregateRef aggregate, List<QualityFinding> findings) {
        if (jdbc == null || runId == null || runId.isBlank() || aggregate == null || findings == null) {
            return;
        }
        for (QualityFinding finding : findings) {
            try {
                jdbc.update(
                        """
                        INSERT INTO legal_ai_quality_finding
                          (finding_id, run_id, tenant_id, aggregate_type, aggregate_id, rule_id, rule_version,
                           severity, evidence_ref, repair_target, detail_json, create_dt)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                        """,
                        hasText(finding.findingId()) ? finding.findingId() : newId(),
                        runId,
                        aggregate.tenantId(),
                        aggregate.aggregateType(),
                        aggregate.aggregateId(),
                        finding.ruleId(),
                        finding.ruleVersion(),
                        finding.severity().name(),
                        finding.evidenceRef(),
                        finding.repairTarget(),
                        "{}",
                        Timestamp.from(Instant.now()));
            } catch (RuntimeException observationFailure) {
                log.warn("platform quality finding failed runId={}: {}", runId, observationFailure.getMessage());
            }
        }
    }

    @Override
    public List<QualityFinding> findByRunId(String runId) {
        if (jdbc == null || runId == null || runId.isBlank()) {
            return List.of();
        }
        try {
            return jdbc.query(
                    """
                    SELECT finding_id, rule_id, severity, evidence_ref, repair_target, rule_version
                      FROM legal_ai_quality_finding WHERE run_id=? ORDER BY create_dt
                    """,
                    (rs, row) -> new QualityFinding(
                            rs.getString("finding_id"),
                            rs.getString("rule_id"),
                            FindingSeverity.valueOf(rs.getString("severity")),
                            rs.getString("evidence_ref"),
                            rs.getString("repair_target"),
                            Map.of(),
                            rs.getString("rule_version")),
                    runId);
        } catch (RuntimeException observationFailure) {
            log.warn("platform quality find failed runId={}: {}", runId, observationFailure.getMessage());
            return List.of();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
