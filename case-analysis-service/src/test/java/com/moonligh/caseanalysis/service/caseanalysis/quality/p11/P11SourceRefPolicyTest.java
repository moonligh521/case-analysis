package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import org.junit.jupiter.api.Test;

class P11SourceRefPolicyTest {
    private final P11ValidationContext context =
            P11ValidationContext.from(P11TestFixtures.clean("CONTRACT"));

    @Test
    void validatesEachSourceTypeByItsOwnContract() {
        assertTrue(P11SourceRefPolicy.valid(new SourceRef(
                "a", "材料.pdf", 1, 2, "f", "quote", null,
                SourceRefType.MATERIAL_SEGMENT, "f"), context));
        assertFalse(P11SourceRefPolicy.valid(new SourceRef(
                null, null, null, null, "f", "quote", null,
                SourceRefType.MATERIAL_SEGMENT, "f"), context));

        String authorityId = context.allAuthorityRefs().get(0).getRetrievalHitId();
        assertTrue(P11SourceRefPolicy.valid(new SourceRef(
                null, null, null, null, null, "法条正文", null,
                SourceRefType.RETRIEVAL_HIT, authorityId), context));
        assertTrue(P11SourceRefPolicy.valid(new SourceRef(
                null, null, null, null, "statement", "用户陈述", null,
                SourceRefType.USER_STATEMENT, "statement"), context));
        assertTrue(P11SourceRefPolicy.valid(new SourceRef(
                null, null, null, null, null, null, null,
                SourceRefType.LAWYER_CONFIRMATION, "confirmation-1"), context));
        assertTrue(P11SourceRefPolicy.valid(new SourceRef(
                null, null, null, null, null, null, null,
                SourceRefType.UPSTREAM_OBJECT, context.canonicalFacts().get(0).getCaseFactId()), context));
        assertTrue(P11SourceRefPolicy.valid(new SourceRef(
                null, null, null, null, null, null, null,
                SourceRefType.RULE, "CONTRACT_CORE:1.1.0:PERFORMANCE"), context));
    }
}
