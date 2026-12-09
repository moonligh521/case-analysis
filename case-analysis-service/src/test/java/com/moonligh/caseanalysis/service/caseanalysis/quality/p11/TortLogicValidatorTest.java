package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TortLogicValidatorTest {
    private final TortLogicValidator validator = new TortLogicValidator();

    @Test
    void cleanTortPasses() {
        var doc = P11TestFixtures.clean("TORT");
        assertEquals("当前争点法律意见（IssueConclusion 只读投影，含待核边界）", doc.getResults().getOpinion().getTitle());
        var issues = validator.validate(P11ValidationContext.from(doc));
        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER), issues.toString());
    }

    @Test
    void damageAloneCannotEstablishTort() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getElements().add(
                P11TestFixtures.element("damage", "TORT", "DAMAGE", SupportStatus.SUPPORTED));
        doc.getOrganize().getElements().add(
                P11TestFixtures.element("liability", "TORT", "TORT_ACT", SupportStatus.UNSUPPORTED));
        doc.getAnalysisIssues().get(0).setElementIds(List.of("damage", "liability"));
        assertCode(doc, "TORT_DAMAGE_AS_LIABILITY", List.of("issue-1", "damage", "liability"));
    }

    @Test
    void temporalSequenceAloneCannotEstablishCausation() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence", "TEMPORAL_SEQUENCE", "行为发生后出现损害"));
        var causation = P11TestFixtures.element("causation", "TORT", "CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("sequence"));
        doc.getOrganize().getElements().add(causation);
        assertCode(doc, "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION", List.of("causation", "sequence"));
    }

    @Test
    void responsiblePartyRequiresSupportedBasis() {
        var doc = P11TestFixtures.clean("TORT");
        var party = P11TestFixtures.element(
                "responsible", "TORT", "RESPONSIBLE_PARTY", SupportStatus.SUPPORTED);
        doc.getOrganize().getElements().add(party);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("responsible"));
        assertCode(doc, "TORT_RESPONSIBLE_PARTY_UNSUPPORTED", List.of("issue-1", "responsible"));
    }

    @Test
    void commaSeparatedRatioTechnicalAndDamagesEachBlockWithoutSources() {
        var doc = P11TestFixtures.clean("TORT");
        LinkedHashMap<String, Object> section = new LinkedHashMap<>();
        section.put("issueId", "issue-1");
        section.put("canonicalIds", doc.getResults().getOpinion().getSections().get(0).get("canonicalIds"));
        section.put("conclusion", "责任比例为70%，医学参与度为80%，损害赔偿金额为120000元");
        section.put("sourceRefs", List.of(P11TestFixtures.source("ev-support")));
        doc.getResults().getOpinion().setSections(List.of(section));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(has(issues, "TORT_MODEL_ASSIGNED_RATIO"), issues.toString());
        assertTrue(has(issues, "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION"), issues.toString());
        assertTrue(has(issues, "TORT_MODEL_DETERMINED_DAMAGES"), issues.toString());
    }

    @Test
    void quotedPartyTechnicalClaimsDoNotTriggerDeterminationBlocks() {
        var doc = P11TestFixtures.clean("TORT");
        var row = doc.getResults().getOpinion().getSections().get(0);
        row.put("conclusion", "责任及损失均待核验");
        row.put("partyArguments", Map.of(
                "claimant", "原告主张责任比例80%，医学参与度30%，赔偿金额20万元",
                "respondent", "被告否认应赔偿"));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> Set.of(
                        "TORT_MODEL_ASSIGNED_RATIO",
                        "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION",
                        "TORT_MODEL_DETERMINED_DAMAGES").contains(i.code())), issues.toString());
    }

    @Test
    void canonicalCausalMechanismSupportAllowsTechnicalCausation() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", "医学参与度为80%");
        var mechanism = P11TestFixtures.caseFact(
                "mechanism", "CAUSAL_MECHANISM", "鉴定明确外力直接造成损伤，参与度80%");
        doc.getOrganize().getCaseFacts().add(mechanism);
        var causation = P11TestFixtures.element(
                "medical-causation", "TORT", "MEDICAL_CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("mechanism"));
        doc.getOrganize().getElements().add(causation);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("medical-causation"));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i ->
                "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION".equals(i.code())), issues.toString());
    }

    @Test
    void causalMechanismForAnotherIssueDoesNotGloballyAuthorizeTechnicalOutput() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0)
                .put("conclusion", "医学参与度为80%");
        var mechanism = P11TestFixtures.caseFact(
                "other-mechanism", "CAUSAL_MECHANISM", "另一争点鉴定因果");
        doc.getOrganize().getCaseFacts().add(mechanism);
        var causation = P11TestFixtures.element(
                "other-causation", "TORT", "MEDICAL_CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("other-mechanism"));
        doc.getOrganize().getElements().add(causation);

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION"));
    }

    @Test
    void damageAmountMatchingLossItemCanonicalPayloadPasses() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", "损害赔偿金额为120000元");
        var amountFact = P11TestFixtures.caseFact("amount-fact", "LOSS_ITEMS", "医疗费合计120000元");
        amountFact.setPayload(Map.of("amount", "120000", "currency", "CNY"));
        doc.getOrganize().getCaseFacts().add(amountFact);
        var loss = P11TestFixtures.element("loss-items", "TORT", "LOSS_ITEMS", SupportStatus.SUPPORTED);
        loss.setSupportingFactIds(List.of("amount-fact"));
        doc.getOrganize().getElements().add(loss);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("loss-items"));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> "TORT_MODEL_DETERMINED_DAMAGES".equals(i.code())),
                issues.toString());
    }

    @Test
    void damageAmountWithoutMatchingCanonicalSourceBlocks() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", "损害赔偿金额为120000元");
        var amountFact = P11TestFixtures.caseFact("amount-fact", "LOSS_ITEMS", "医疗费合计120000元");
        amountFact.setPayload(Map.of("amount", "120000"));
        amountFact.setSourceRefs(List.of());
        doc.getOrganize().getCaseFacts().add(amountFact);
        var loss = P11TestFixtures.element("loss-items", "TORT", "LOSS_ITEMS", SupportStatus.SUPPORTED);
        loss.setSupportingFactIds(List.of("amount-fact"));
        doc.getOrganize().getElements().add(loss);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("loss-items"));

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_DETERMINED_DAMAGES"));
    }

    @Test
    void responsibilityRatioNeedsSameIssueCanonicalFactWithSource() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", "责任比例为70%");
        var ratio = P11TestFixtures.caseFact("ratio-fact", "ATTRIBUTION_BASIS", "责任比例为70%");
        doc.getOrganize().getCaseFacts().add(ratio);
        var basis = P11TestFixtures.element(
                "basis", "TORT", "ATTRIBUTION_BASIS", SupportStatus.SUPPORTED);
        basis.setSupportingFactIds(List.of("ratio-fact"));
        doc.getOrganize().getElements().add(basis);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("basis"));

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "TORT_MODEL_ASSIGNED_RATIO".equals(i.code())));
    }

    @Test
    void secondUnsupportedRatioCannotHideBehindFirstSupportedRatio() {
        var doc = ratioDocument("责任比例为70%，另承担30%", "责任比例为70%");

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_ASSIGNED_RATIO"));
    }

    @Test
    void nestedSecondRatioIsAlsoValidated() {
        var doc = ratioDocument("责任比例为70%", "责任比例为70%");
        doc.getResults().getOpinion().getSections().get(0).put(
                "nextActions", List.of(Map.of("text", "责任份额为30%")));

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_ASSIGNED_RATIO"));
    }

    @Test
    void secondUnsupportedMoneyCannotHideBehindFirstSupportedMoney() {
        var doc = lossDocument(
                "损害赔偿金额为120000元，护理费另计3000元",
                "医疗费合计120000元");

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_DETERMINED_DAMAGES"));
    }

    @Test
    void anyMatchingValueAmongMultipleCanonicalAmountsPasses() {
        var doc = lossDocument(
                "损害赔偿金额为200元",
                "医疗费100元，护理费200.00元");

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "TORT_MODEL_DETERMINED_DAMAGES".equals(i.code())));
    }

    @Test
    void moneyValueDoesNotSupportSameNumberPercentage() {
        var doc = ratioDocument("责任比例为30%", "损失金额30元");

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_ASSIGNED_RATIO"));
    }

    @Test
    void ordinaryWordContainingAfterIsNotTemporalSequenceEvidence() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "follow-up", "DIAGNOSIS_TREATMENT", "后续治疗已经完成"));
        var causation = P11TestFixtures.element("causation", "TORT", "CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("follow-up"));
        doc.getOrganize().getElements().add(causation);

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION".equals(i.code())));
    }

    @Test
    void temporalSequenceWithCanonicalMechanismDoesNotBlockCausation() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence", "TEMPORAL_SEQUENCE", "碰撞后出现伤情"));
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "mechanism", "CAUSAL_MECHANISM", "外力直接造成骨折"));
        var causation = P11TestFixtures.element("causation", "TORT", "CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("sequence", "mechanism"));
        doc.getOrganize().getElements().add(causation);

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION".equals(i.code())));
    }

    @Test
    void twoTemporalSequencesStillCannotEstablishCausation() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence-1", "TEMPORAL_SEQUENCE", "碰撞后疼痛"));
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence-2", "TEMPORAL_SEQUENCE", "疼痛后就医"));
        var causation = P11TestFixtures.element("causation", "TORT", "CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("sequence-1", "sequence-2"));
        doc.getOrganize().getElements().add(causation);

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION"));
    }

    @Test
    void multipleTemporalSequencesWithSourceBackedMechanismPass() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence-1", "TEMPORAL_SEQUENCE", "碰撞后疼痛"));
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence-2", "TEMPORAL_SEQUENCE", "疼痛后就医"));
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "mechanism", "CAUSAL_MECHANISM", "外力直接造成骨折"));
        var causation = P11TestFixtures.element("causation", "TORT", "CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("sequence-1", "sequence-2", "mechanism"));
        doc.getOrganize().getElements().add(causation);

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION".equals(i.code())));
    }

    @Test
    void userStatedOrUnanchoredMechanismUsesIndependentUnverifiedCode() {
        for (List<SourceRef> refs : List.of(
                List.of(new SourceRef(
                        null, null, null, null, "statement-1", "用户认为碰撞导致损伤", null,
                        SourceRefType.USER_STATEMENT, "statement-1")),
                List.<SourceRef>of())) {
            var doc = P11TestFixtures.clean("TORT");
            var mechanism = P11TestFixtures.caseFact(
                    "mechanism", "CAUSAL_MECHANISM", "碰撞导致损伤");
            mechanism.setSourceRefs(refs);
            doc.getOrganize().getCaseFacts().add(mechanism);
            var causation = P11TestFixtures.element(
                    "causation", "TORT", "CAUSATION", SupportStatus.PARTIALLY_SUPPORTED);
            causation.setSupportingFactIds(List.of("mechanism"));
            doc.getOrganize().getElements().add(causation);

            var issues = validator.validate(P11ValidationContext.from(doc));

            P11QualityIssue issue = issues.stream()
                    .filter(i -> "TORT_CAUSATION_MECHANISM_UNVERIFIED".equals(i.code()))
                    .findFirst().orElseThrow();
            assertEquals("因果机制仅有用户陈述或缺少材料来源，尚未核验", issue.message());
            assertEquals("STEP2/P03", issue.repairStep());
            assertTrue(issues.stream().noneMatch(i ->
                    "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION".equals(i.code())));
        }
    }

    @Test
    void temporalCodeRequiresEverySupportingFactToBeTemporal() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "sequence", "TEMPORAL_SEQUENCE", "碰撞后就医"));
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "diagnosis", "DIAGNOSIS_TREATMENT", "诊断为骨折"));
        var causation = P11TestFixtures.element(
                "causation", "TORT", "CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("sequence", "diagnosis"));
        doc.getOrganize().getElements().add(causation);

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION".equals(i.code())));
    }

    @Test
    void commaSeparatedTechnicalAndRatioRequireTheirOwnSources() {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0)
                .put("conclusion", "鉴定认定参与度30%，责任比例30%");
        var mechanism = P11TestFixtures.caseFact(
                "mechanism", "CAUSAL_MECHANISM", "鉴定认定参与度30%");
        doc.getOrganize().getCaseFacts().add(mechanism);
        var causation = P11TestFixtures.element(
                "causation", "TORT", "MEDICAL_CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("mechanism"));
        doc.getOrganize().getElements().add(causation);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("causation"));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(has(issues, "TORT_MODEL_ASSIGNED_RATIO"), issues.toString());
        assertTrue(issues.stream().noneMatch(i ->
                "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION".equals(i.code())), issues.toString());
    }

    @Test
    void plainResponsibilityRatioUsesOnlyRatioSources() {
        var doc = ratioDocument("责任比例30%", "责任比例30%");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> Set.of(
                        "TORT_MODEL_ASSIGNED_RATIO",
                        "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION").contains(i.code())), issues.toString());
    }

    @Test
    void ratioAndTechnicalPercentagesUseNearestLabelsInBothOrders() {
        for (String assertion : List.of(
                "责任比例70%，医学参与度80%",
                "医学参与度80%，责任比例70%")) {
            var doc = ratioAndTechnicalDocument(assertion, "责任比例70%", "鉴定认定参与度80%");

            var issues = validator.validate(P11ValidationContext.from(doc));

            assertTrue(issues.stream().noneMatch(i -> Set.of(
                            "TORT_MODEL_ASSIGNED_RATIO",
                            "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION").contains(i.code())),
                    assertion + ": " + issues);
        }
    }

    @Test
    void missingTechnicalPercentageSourceDoesNotBorrowRatioSource() {
        var doc = ratioDocument("责任比例70%，医学参与度80%", "责任比例70%");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> "TORT_MODEL_ASSIGNED_RATIO".equals(i.code())),
                issues.toString());
        assertTrue(has(issues, "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION"), issues.toString());
    }

    @Test
    void sameNumericValueStillRequiresBothClassifiedSources() {
        var doc = ratioDocument("责任比例30%，医学参与度30%", "责任比例30%");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> "TORT_MODEL_ASSIGNED_RATIO".equals(i.code())),
                issues.toString());
        assertTrue(has(issues, "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION"), issues.toString());
    }

    @Test
    void missingCoreTortElementCannotYieldCertainLiability() {
        for (String code : List.of("PROTECTED_INTEREST", "TORT_ACT", "ATTRIBUTION_BASIS", "CAUSATION")) {
            var doc = P11TestFixtures.clean("TORT");
            var missing = P11TestFixtures.element("missing-" + code, "TORT", code, SupportStatus.UNSUPPORTED);
            doc.getOrganize().getElements().add(missing);
            doc.getAnalysisIssues().get(0).setElementIds(List.of(missing.getElementId()));
            assertCode(doc, "TORT_CERTAINTY_WITH_MISSING_ELEMENT", List.of("issue-1", missing.getElementId()));
        }
    }

    private void assertCode(
            com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument doc,
            String code,
            List<String> relatedIds) {
        P11QualityIssue issue = validator.validate(P11ValidationContext.from(doc)).stream()
                .filter(i -> code.equals(i.code())).findFirst().orElseThrow();
        assertEquals(P11IssueSeverity.BLOCKER, issue.severity());
        assertEquals(relatedIds, issue.relatedIds());
        assertEquals("STEP2/P03", issue.repairStep());
    }

    private static boolean has(List<P11QualityIssue> issues, String code) {
        return issues.stream().anyMatch(i -> code.equals(i.code()) && i.severity() == P11IssueSeverity.BLOCKER);
    }

    private static com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument ratioDocument(
            String result, String canonical) {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", result);
        var fact = P11TestFixtures.caseFact("ratio-fact", "ATTRIBUTION_BASIS", canonical);
        doc.getOrganize().getCaseFacts().add(fact);
        var basis = P11TestFixtures.element("basis", "TORT", "ATTRIBUTION_BASIS", SupportStatus.SUPPORTED);
        basis.setSupportingFactIds(List.of("ratio-fact"));
        doc.getOrganize().getElements().add(basis);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("basis"));
        return doc;
    }

    private static com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument lossDocument(
            String result, String canonical) {
        var doc = P11TestFixtures.clean("TORT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", result);
        var fact = P11TestFixtures.caseFact("loss-fact", "LOSS_ITEMS", canonical);
        doc.getOrganize().getCaseFacts().add(fact);
        var loss = P11TestFixtures.element("loss", "TORT", "LOSS_ITEMS", SupportStatus.SUPPORTED);
        loss.setSupportingFactIds(List.of("loss-fact"));
        doc.getOrganize().getElements().add(loss);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("loss"));
        return doc;
    }

    private static com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument
            ratioAndTechnicalDocument(String result, String ratioText, String technicalText) {
        var doc = ratioDocument(result, ratioText);
        var mechanism = P11TestFixtures.caseFact(
                "mechanism", "CAUSAL_MECHANISM", technicalText);
        doc.getOrganize().getCaseFacts().add(mechanism);
        var causation = P11TestFixtures.element(
                "causation", "TORT", "MEDICAL_CAUSATION", SupportStatus.SUPPORTED);
        causation.setSupportingFactIds(List.of("mechanism"));
        doc.getOrganize().getElements().add(causation);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("basis", "causation"));
        return doc;
    }
}
