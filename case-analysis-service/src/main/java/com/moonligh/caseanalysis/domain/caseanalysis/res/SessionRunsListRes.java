package com.moonligh.caseanalysis.domain.caseanalysis.res;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * nodeRuns 列表响应（环形缓冲，默认 newest-first）。
 */
@Data
public class SessionRunsListRes {

    private String sessionId;

    private List<NodeRunRecord> items = new ArrayList<>();
}
