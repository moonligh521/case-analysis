package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemRegenReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemStatusReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionConfirmReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionRejectReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.AttachmentRemoveReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsReAuditReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsRegenReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsExportReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.ExportStatusReq;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.req.CaseDeleteReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemRegenRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemStatusRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionRunsListRes;
import com.moonligh.caseanalysis.infra.export.DocxExportResult;

/**
 * 案情分析编排器：会话 CRUD + StageRunner（三阶段）+ ResultComposite（五成果+质检）。
 */
public interface CaseAnalysisOrchestrator {

    /** 创建新会话 */
    String createSession();

    /** 列出会话 */
    SessionListRes list(int limit);

    /** 详情 */
    SessionDetailRes detail(String sessionId);

    /** 仅返回 next-step 轮询所需字段，避免序列化全量快照。 */
    NextStepStatusRes nextStepStatus(String sessionId);

    /** 按当前层 revision 幂等启动唯一允许的下一阶段。 */
    NextStepRes nextStep(NextStepReq req);

    /**
     * 从当前会话移除误传附件。仅解除本会话绑定和派生分析数据，
     * 不删除原始文件或可被其他会话复用的 OCR 缓存。
     */
    SessionDetailRes removeAttachment(AttachmentRemoveReq req);

    /** nodeRuns 列表（newest-first） */
    SessionRunsListRes listRuns(String sessionId);

    /** 删除 */
    void delete(CaseDeleteReq req);

    /** 异步启动单条争议焦点阐述重生成 */
    DisputeItemRegenRes regenDisputeItem(DisputeItemRegenReq req);

    /** 单条争议焦点阐述状态轮询 */
    DisputeItemStatusRes disputeItemStatus(DisputeItemStatusReq req);

    /** 异步启动单 Tab 重生成 */
    SessionDetailRes startRegenTab(ResultsRegenReq req);

    /** 用户显式触发 P11-only 重审，不重新生成任一成果 Tab。 */
    SessionDetailRes reAuditResults(ResultsReAuditReq req);

    /** 五成果合并导出 Word（文件名：法律意见分析.docx） */
    DocxExportResult exportResults(ResultsExportReq req);

    /** 查询持久化导出任务；只读，不创建或重试任务。 */
    ExportOutboxRecord exportStatus(ExportStatusReq req);

    /** 主体映射确认：校验证据、投影映射、新建 snapshot，标记成果需重审。 */
    SessionDetailRes confirmPartyResolution(PartyResolutionConfirmReq req);

    /** 主体映射驳回。 */
    SessionDetailRes rejectPartyResolution(PartyResolutionRejectReq req);

    /** 主体同一性任务人工结论（VERIFY_SAME / VERIFY_DIFFERENT / NOT_RELATED / REQUEST_EVIDENCE）。 */
    SessionDetailRes resolvePartyIdentity(
            com.moonligh.caseanalysis.domain.caseanalysis.req.PartyIdentityResolveReq req);

    /** 事实冲突人工裁决。 */
    SessionDetailRes resolveFactConflict(FactLedgerResolveConflictReq req);
}
