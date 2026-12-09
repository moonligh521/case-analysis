package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.CaseParty;
import java.util.List;
import org.junit.jupiter.api.Test;

class PkuLawPartyParserTest {

    @Test
    void parsesYuTitle() {
        List<CaseParty> parties = PkuLawPartyParser.infer(
                "上某与山西四建集团有限公司买卖合同纠纷一审民事判决书", null);
        assertEquals(2, parties.size());
        assertEquals(CaseParty.ROLE_PLAINTIFF, parties.get(0).getRole());
        assertEquals("上某", parties.get(0).getName());
        assertEquals(CaseParty.ROLE_DEFENDANT, parties.get(1).getRole());
        assertEquals("山西四建集团有限公司", parties.get(1).getName());
    }

    @Test
    void parsesSuTitle() {
        List<CaseParty> parties = PkuLawPartyParser.infer("张某诉刘某借款合同纠纷案", null);
        assertEquals("张某", parties.get(0).getName());
        assertEquals("刘某", parties.get(1).getName());
        assertEquals(CaseParty.ROLE_PLAINTIFF, parties.get(0).getRole());
        assertEquals(CaseParty.ROLE_DEFENDANT, parties.get(1).getRole());
    }

    @Test
    void prefersTrialProcess() {
        List<CaseParty> parties = PkuLawPartyParser.infer(
                "买卖合同纠纷一审民事判决书",
                "原告上某与被告山西四建集团有限公司买卖合同纠纷一案，本院于2020年7月16日受理");
        assertEquals("上某", parties.get(0).getName());
        assertEquals("山西四建集团有限公司", parties.get(1).getName());
    }

    @Test
    void mergesIntoExistingAgentsWithoutDuplicate() {
        CaseParty agent = CaseParty.of(CaseParty.ROLE_AGENT, "黄某", "山西大士律师事务所");
        List<CaseParty> merged = PkuLawPartyParser.merge(
                List.of(agent),
                "上某与山西四建集团有限公司买卖合同纠纷一审民事判决书",
                "原告上某与被告山西四建集团有限公司买卖合同纠纷一案");
        assertEquals(3, merged.size());
        assertTrue(merged.stream().anyMatch(p -> p.getRole() != null && p.getRole() == CaseParty.ROLE_PLAINTIFF));
        assertTrue(merged.stream().anyMatch(p -> p.getRole() != null && p.getRole() == CaseParty.ROLE_DEFENDANT));
        assertTrue(merged.stream().anyMatch(p -> p.getRole() != null && p.getRole() == CaseParty.ROLE_AGENT));
    }
}
