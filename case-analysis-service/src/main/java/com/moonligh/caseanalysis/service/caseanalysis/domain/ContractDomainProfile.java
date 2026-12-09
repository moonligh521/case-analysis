package com.moonligh.caseanalysis.service.caseanalysis.domain;

import com.moonligh.caseanalysis.analysis.CaseTypeProfile;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactSeedGuard;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ContractDomainProfile implements CaseDomainProfile {
    @Override public CaseDomainType type() { return CaseDomainType.CONTRACT; }
    @Override public boolean supports(CaseOrganizeSnapshot s) {
        String c = s == null || s.getCauseOfAction() == null ? "" : s.getCauseOfAction();
        return CaseTypeProfile.matchesContract(c);
    }
    @Override public void enrichOrganize(CaseOrganizeSnapshot s) { OrganizeFactSeedGuard.enrichContract(s); }
    @Override public List<CaseElementSlot> buildElementSlots(CaseOrganizeSnapshot s) {
        return slots(s, new String[][] {
                {"合同成立与主体", "合同", "签订", "盖章", "授权", "协议"},
                {"履行与交付验收", "交付", "验收", "到货", "履行", "供货"},
                {"付款条件与期限", "付款", "支付", "价款", "货款", "结算", "发票"},
                {"违约事实与通知", "违约", "逾期", "催告", "解除", "拒付", "欠付"},
                {"损失与违约责任", "违约金", "损失", "赔偿", "利息", "损害"}
        });
    }
    @Override public String retrievalFocus() { return "合同成立、履行、交付验收、付款、违约与损失"; }

    private static List<CaseElementSlot> slots(CaseOrganizeSnapshot s, String[][] defs) {
        List<CaseElementSlot> out = new ArrayList<>();
        for (String[] def : defs) out.add(DomainSlotBuilder.slot("CONTRACT", def[0], def, s,
                "该要件未确认时，不得直接认定合同责任范围。"));
        return out;
    }
}
