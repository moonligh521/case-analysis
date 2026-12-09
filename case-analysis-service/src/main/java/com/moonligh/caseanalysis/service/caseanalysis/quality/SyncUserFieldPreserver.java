package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;

/**
 * 同步案情用户录入字段保真：概要/分析重点/法院/法官以请求为准，模型不得覆盖。
 */
public final class SyncUserFieldPreserver {

    private SyncUserFieldPreserver() {}

    /**
     * 将用户提交的四项写入快照（含空串）；忽略模型对这四项的改写。
     *
     * @param snap 模型解析后的快照（attachmentDigest 等可保留）
     * @param req  用户同步请求
     */
    public static void apply(CaseSyncSnapshot snap, SyncRunReq req) {
        if (snap == null || req == null) {
            return;
        }
        snap.setSummary(nullToEmpty(req.getSummary()));
        snap.setAnalysisFocus(nullToEmpty(req.getAnalysisFocus()));
        snap.setOurRole(nullToEmpty(req.getOurRole()));
        snap.setGoal(nullToEmpty(req.getGoal()));
        snap.setCourt(nullToEmpty(req.getCourt()));
        snap.setJudge(nullToEmpty(req.getJudge()));
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}
