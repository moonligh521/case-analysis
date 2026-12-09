package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 同步案情运行请求。
 */
@Data
public class SyncRunReq {

    /** 会话 id（亦可传 caseId） */
    @NotBlank(message = "sessionId 不能为空")
    @JsonAlias("caseId")
    private String sessionId;

    /** 案情概要 */
    private String summary;

    /** 分析重点 */
    private String analysisFocus;

    /** 我方诉讼地位/角色；兼容旧 litigationPosition 字段。 */
    @JsonAlias({"litigationPosition", "partyRole"})
    private String ourRole;

    /** 本次分析或诉讼目标。 */
    @JsonAlias({"litigationGoal", "analysisGoal"})
    private String goal;

    /** 承办法院 */
    private String court;

    /** 承办法官 */
    private String judge;

    /** 推荐：结构化附件包（优先于 attachmentTexts） */
    private List<AttachmentSyncPack> attachmentPacks = new ArrayList<>();

    /** 附件已抽取文本（可多段） */
    private List<String> attachmentTexts = new ArrayList<>();

    /** 服务端门禁构建的案件级事实集，不接受客户端作为证据输入。 */
    private CaseMaterialFactSet caseMaterialFactSet;
}
