package com.moonligh.caseanalysis.material;

import java.util.List;

/** analysis 读取页段覆盖率与原子事实的唯一入口。 */
public interface MaterialFactQuery {

    /** COMPLETE / PARTIAL_ACCEPTED / 其它；无记录返回 null。 */
    String coverageStatus(String attachmentId, String materialVersion);

    List<MaterialAtomicFact> findFactsByIds(List<String> factIds, int limit);

    List<String> findFactIdsForAttachments(List<String> attachmentIds, int limit);

    /** 按会话的已确认附件版本归并、持久化并返回案件级事实集。 */
    CaseMaterialFactSet rebuildCaseFactSet(String sessionId, List<MaterialAttachmentRef> attachments,
            String analysisFocus);

    /** 查询指定会话的最新案件级事实集；无已生成版本时返回 null。 */
    CaseMaterialFactSet findLatestCaseFactSet(String sessionId);
}
