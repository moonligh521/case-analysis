package com.moonligh.caseanalysis.domain.caseanalysis.res;

import java.time.LocalDateTime;
import lombok.Data;

/**
 * 案情分析会话列表单项。
 */
@Data
public class SessionListItem {

    /** 会话 id */
    private String sessionId;

    /** 展示标题 */
    private String title;

    /** 业务模块标识，固定 CASE_ANALYSIS，与文书起草 LEGAL_DOCUMENT_DRAFT 区分 */
    private String module = "CASE_ANALYSIS";

    /** 案由（来自梳理快照） */
    private String causeOfAction;

    /** 我方当事人摘要（起诉方） */
    private String party;

    /** 当前步骤：1 同步 / 2 梳理 / 3 焦点 / 4 成果 */
    private Integer step;

    /** 会话状态：1 就绪 / 2 进行中 / 3 失败 / 4 完成 */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
