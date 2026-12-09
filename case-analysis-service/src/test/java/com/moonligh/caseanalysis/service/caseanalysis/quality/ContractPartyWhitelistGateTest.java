package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractPartyWhitelistGateTest {

    @Test
    void bodyFragmentBlockedSignatoryAllowed() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(new ArrayList<>(List.of("苏州某科技有限公司", "某处正文碎片甲")));
        snap.setDefendants(new ArrayList<>(List.of("合肥某贸易有限公司")));

        List<ContractPartyWhitelistGate.PartyCandidate> candidates = List.of(
                new ContractPartyWhitelistGate.PartyCandidate(
                        "苏州某科技有限公司", "CONTRACT_SIGNATORY", "PLAINTIFF"),
                new ContractPartyWhitelistGate.PartyCandidate(
                        "某处正文碎片甲", "BODY_NER", "PLAINTIFF"),
                new ContractPartyWhitelistGate.PartyCandidate(
                        "合肥某贸易有限公司", "SEAL_PAGE", "DEFENDANT"));

        ContractPartyWhitelistGate.GateResult result =
                ContractPartyWhitelistGate.validate(snap, candidates);

        assertEquals(List.of("苏州某科技有限公司"), snap.getPlaintiffs());
        assertEquals(List.of("合肥某贸易有限公司"), snap.getDefendants());
        assertFalse(snap.getPlaintiffs().contains("某处正文碎片甲"));
        assertTrue(result.cleanedPollution());
        assertFalse(result.residualPollution());
        assertFalse(result.polluted());
        assertTrue(result.defects().stream().anyMatch(d -> d.getCode() == CriticalDefectCode.PARTY_POLLUTION));
    }

    @Test
    void syncSummaryPartiesNotTreatedAsResidualPollution() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(new ArrayList<>(List.of("苏州某公司", "某处正文碎片甲")));
        snap.setDefendants(new ArrayList<>(List.of("合肥某公司")));

        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("代理苏州某公司。我方与合肥某公司签订采购合同。");

        ContractPartyWhitelistGate.GateResult result =
                ContractPartyWhitelistGate.validate(snap, sync);

        assertEquals(List.of("苏州某公司"), snap.getPlaintiffs());
        assertEquals(List.of("合肥某公司"), snap.getDefendants());
        assertFalse(result.residualPollution());
        assertTrue(result.cleanedPollution());
    }

    @Test
    void userConfirmedPartyAllowed() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(new ArrayList<>(List.of("用户确认公司")));
        snap.setDefendants(new ArrayList<>());

        List<ContractPartyWhitelistGate.PartyCandidate> candidates = List.of(
                new ContractPartyWhitelistGate.PartyCandidate(
                        "用户确认公司", "USER_CONFIRMED", "PLAINTIFF"));

        ContractPartyWhitelistGate.GateResult result =
                ContractPartyWhitelistGate.validate(snap, candidates);

        assertEquals(List.of("用户确认公司"), snap.getPlaintiffs());
        assertTrue(result.defects().isEmpty());
    }
}
