package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

/**
 * P03 待核项不变量检查：账本产生的确定性缺口不得在最终快照中丢失。
 * 生产第一阶段以 WARN 模式记录指标，不阻断落库。
 */
@Slf4j
public final class PendingCheckInvariant {

    public enum Mode {
        WARN,
        ERROR
    }

    private static volatile Mode mode = Mode.WARN;

    private PendingCheckInvariant() {}

    public static void setMode(Mode newMode) {
        mode = newMode == null ? Mode.WARN : newMode;
    }

    public static void enforce(P03EvidenceLedger ledger, CaseOrganizeSnapshot snapshot) {
        if (ledger == null || snapshot == null) {
            return;
        }
        PendingCheckMerger.migrateLegacyIfNeeded(snapshot);
        List<PendingCheck> ledgerItems = ledger.deterministicPendingCheckItems();
        if (ledgerItems == null || ledgerItems.isEmpty()) {
            return;
        }
        Set<String> snapshotIds = new HashSet<>(PendingCheckMerger.checkIds(snapshot.getPendingCheckItems()));
        List<String> missing = new ArrayList<>();
        for (PendingCheck item : ledgerItems) {
            if (item == null || !StringUtils.hasText(item.getCheckId())) {
                continue;
            }
            if (!"DETERMINISTIC_GAP".equals(item.getKind())) {
                continue;
            }
            if ("CONFIRMED".equals(item.getStatus()) || "REJECTED".equals(item.getStatus())
                    || "SUPERSEDED".equals(item.getStatus())) {
                continue;
            }
            if (!snapshotIds.contains(item.getCheckId())) {
                missing.add(item.getCheckId());
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        PendingCheckMetrics.recordLost("finalize", "DETERMINISTIC_GAP", missing.size());
        PendingCheckMetrics.recordInvariantFailure();
        String message = "P03_PENDING_CHECK_LOST: " + missing;
        if (mode == Mode.ERROR) {
            throw new IllegalStateException(message);
        }
        log.warn("{} sessionMode={} missingCheckIds={}", message, snapshot.getOrganizeMode(), missing);
    }
}
