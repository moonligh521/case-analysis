package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 进入 Sync 的结构化附件包（确认稿 / digest + 关键片段 + 页索引）。
 */
@Data
public class AttachmentSyncPack {

    /** 附件 ID */
    private String attachmentId;

    /** 文件名 */
    private String fileName;

    /** 进入 Sync 的正文（确认稿 / digest 裁剪后） */
    private String body;

    /** 关键片段（金额/日期/主体等护栏） */
    private List<AttachmentCriticalSnippet> criticalSnippets = new ArrayList<>();

    /** 未进入 body 的成功页一行索引 */
    private List<AttachmentPageIndexLine> pageIndex = new ArrayList<>();

    /** 质量：OK | DEGRADED | FAILED */
    private String quality;

    /** 来源：ORGANIZED | DIGEST | FALLBACK */
    private String source;

    /** body 字符数 */
    private Integer bodyChars;

    /** digest 字符数 */
    private Integer digestChars;

    /** 整理稿字符数 */
    private Integer organizedChars;

    /** 生成 body 所用的材料卡版本，供 Sync/P03 审计与失效追踪；不属于 OCR 版本。 */
    private String materialCardVersion;

    /** 本次材料卡是否复用；与 OCR 缓存命中独立。 */
    private Boolean materialCardCacheHit;

    /** 材料事实包原文；P03 的关键事实输入，不参与正文摘要截断。 */
    private String factPackJson;

    /** P03 启动前审计材料卡是否已完成；PENDING/STALE 不得静默混入旧同步快照。 */
    private String materialCardStatus;

    /** 页段事实提取质量告警，如 RECTIFICATION_RISK_NOT_EXTRACTED。 */
    private List<String> qualityWarnings = new ArrayList<>();

    /** 已确认 MaterialArtifact 的 OCR revision；P02 新路径只接受该字段非空的包。 */
    private String ocrArtifactRevision;
}
