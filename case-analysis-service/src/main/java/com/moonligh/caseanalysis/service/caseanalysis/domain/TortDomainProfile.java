package com.moonligh.caseanalysis.service.caseanalysis.domain;

import com.moonligh.caseanalysis.analysis.CaseTypeProfile;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactSeedGuard;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TortDomainProfile implements CaseDomainProfile {
    @Override public CaseDomainType type() { return CaseDomainType.TORT; }
    @Override public boolean supports(CaseOrganizeSnapshot s) {
        String c = s == null || s.getCauseOfAction() == null ? "" : s.getCauseOfAction();
        return CaseTypeProfile.matchesTort(c);
    }
    @Override public void enrichOrganize(CaseOrganizeSnapshot s) { OrganizeFactSeedGuard.enrichTort(s); }
    @Override public List<CaseElementSlot> buildElementSlots(CaseOrganizeSnapshot s) {
        String[][] defs = {
                {"侵权行为", "碰撞", "殴打", "坠落", "泄漏", "伤害", "事故"},
                {"损害结果", "受伤", "死亡", "伤残", "医疗", "维修", "财产损失"},
                {"因果关系", "导致", "造成", "因果", "鉴定", "关联"},
                {"过错或免责", "过错", "过失", "故意", "免责", "责任", "比例"},
                {"责任主体", "雇主", "用人单位", "管理人", "平台", "生产者", "车主"},
                {"损失依据", "医疗费", "误工", "护理", "维修费", "票据", "发票", "费用"},
                {"时效线索", "知悉", "发现", "起诉", "催告", "事故日期"}
        };
        List<CaseElementSlot> out = new ArrayList<>();
        for (String[] def : defs) out.add(DomainSlotBuilder.slot("TORT", def[0], def, s,
                "该要件未确认时，责任承担与赔偿范围仅能作初步评估。"));
        return out;
    }
    @Override public String retrievalFocus() { return "侵权行为、损害结果、因果关系、过错、责任主体与赔偿损失"; }
}
