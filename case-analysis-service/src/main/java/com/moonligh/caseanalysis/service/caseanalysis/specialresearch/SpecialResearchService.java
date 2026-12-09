package com.moonligh.caseanalysis.service.caseanalysis.specialresearch;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SpecialResearchStartReq;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisRevisionLayer;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisWriteActionCoordinator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 专项法源研究任务入口。创建异步任务 id；完成后须用户明确「应用研究结果」才改展示结论。
 * 本轮仅落任务元数据，不自动改写当前 LegalResearchSnapshot。
 */
@Service
@RequiredArgsConstructor
public class SpecialResearchService {

    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisWriteActionCoordinator writeCoordinator;

    public Map<String, Object> start(SpecialResearchStartReq req) {
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.ISSUE, "SPECIAL_RESEARCH_START", req,
                false, Map.class, doc -> {
        String taskId = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> meta = doc.getSpecialResearchMeta();
        if (meta == null) {
            meta = new LinkedHashMap<>();
        } else {
            meta = new LinkedHashMap<>(meta);
        }
        meta.put("specialResearchTaskId", taskId);
        meta.put("status", "PENDING");
        meta.put("message", "已创建专项法源研究任务；完成后需手动应用，不会自动改写当前结论");
        if (doc.getLegalResearchSnapshot() != null) {
            meta.put("frozenSnapshotId", doc.getLegalResearchSnapshot().snapshotId());
        }
        doc.setSpecialResearchMeta(meta);
        Map<String, Object> res = new LinkedHashMap<>(meta);
        res.put("sessionId", req.getSessionId());
        return res;
                });
    }

    public Map<String, Object> status(String sessionId) {
        CaseAnalysisSessionDocument doc = repository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在"));
        Map<String, Object> meta = doc.getSpecialResearchMeta();
        if (meta == null || !StringUtils.hasText(String.valueOf(meta.getOrDefault("specialResearchTaskId", "")))) {
            return Map.of("sessionId", sessionId, "status", "NONE");
        }
        Map<String, Object> res = new LinkedHashMap<>(meta);
        res.put("sessionId", sessionId);
        return res;
    }
}
