package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 节点局部恢复的持久化记录；FALLBACK_OK 只能由此映射，不能脱离根因单独出现。 */
@Data
public class RecoveryRecord {
    private String recordId;
    private String node;
    private String retrievalRunId;
    private String failureLayer;
    private String originalStatus;
    /** 兼容旧整型尝试次数。 */
    private Integer attempts;
    private List<RecoveryAttempt> attemptDetails = new ArrayList<>();
    private String finalStatus;
    private String impact;
    private LocalDateTime createdAt;

    @Data
    public static class RecoveryAttempt {
        private String strategy;
        private String status;

        public static RecoveryAttempt of(String strategy, String status) {
            RecoveryAttempt a = new RecoveryAttempt();
            a.setStrategy(strategy);
            a.setStatus(status);
            return a;
        }
    }
}
