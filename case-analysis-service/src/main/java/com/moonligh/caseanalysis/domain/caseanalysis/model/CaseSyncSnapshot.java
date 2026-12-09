package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 同步案情步骤快照。
 */
@Data
public class CaseSyncSnapshot {

    /** 案情概要 */
    private String summary;

    /** 分析重点 */
    private String analysisFocus;

    /** 我方诉讼地位/角色。 */
    private String ourRole;

    /** 本次分析或诉讼目标。 */
    private String goal;

    /** 用户确认的关键事件；仅保存，不由 draft save 触发分析。 */
    private String event;

    /** 承办法院 */
    private String court;

    /** 承办法官 */
    private String judge;

    /** 附件抽取文本摘要列表 */
    private List<String> attachmentDigest = new ArrayList<>();

    /** 不参与摘要截断的材料事实包；P03 用它补齐 attachmentDigest 的可读文本。 */
    private List<String> attachmentFactPacks = new ArrayList<>();

    /** File names aligned with attachmentFactPacks. Kept separately so an empty digest cannot lose an attachment. */
    private List<String> attachmentFactPackNames = new ArrayList<>();

    /** Step 1 选中的附件元数据；正文仍由材料服务作为唯一来源。 */
    private List<Map<String, Object>> selectedAttachments = new ArrayList<>();

    /** 案件级归并事实集标识和准入结果；证据仍回溯到每条 factId。 */
    private String caseFactSetId;
    private String caseReadiness;
    private List<String> caseMissingThemes = new ArrayList<>();
    private List<String> caseQualityWarnings = new ArrayList<>();
}
