package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 某次成果生成固定使用的证据快照，P06--P11 必须共享同一 snapshotId。 */
@Data
public class EvidenceSnapshot {
    private String snapshotId;
    private String sessionId;
    private String retrievalRunId;
    /** 源事实/检索输入的稳定版本；变化时必须创建新快照。 */
    private String sourceRevision;
    private String hash;
    private LocalDateTime createdAt;
    private List<EvidenceRef> evidence = new ArrayList<>();
}
