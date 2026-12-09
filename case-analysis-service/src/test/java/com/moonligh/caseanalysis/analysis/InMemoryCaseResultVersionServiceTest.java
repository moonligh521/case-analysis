package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemoryCaseResultVersionServiceTest {

    private InMemoryCaseResultVersionService versions;

    @BeforeEach
    void setUp() {
        versions = new InMemoryCaseResultVersionService();
    }

    @Test
    void firstRunPublishesOnlyWhenAllTabsCompletedOrLegalNoData() {
        ResultVersion v1 = versions.create("sess-1", "fact-v1");
        markAll(v1.version(), TabResult.completed("judgment"), TabResult.noData("lawApply"),
                TabResult.completed("opinion"), TabResult.completed("evidence"), TabResult.completed("extend"));

        assertEquals(PublishDecision.PUBLISH, versions.evaluate("sess-1", v1.version()));
        versions.publish("sess-1", v1.version());
        assertEquals(1, versions.currentVersion("sess-1"));
        assertEquals("PUBLISHED", versions.findPublishedVersion("sess-1").orElseThrow().status());
    }

    @Test
    void failedTabKeepsOldPublishedVersion() {
        publishComplete("sess-1", "fact-v1");
        ResultVersion v2 = versions.create("sess-1", "fact-v2");
        markAll(v2.version(), TabResult.completed("judgment"), TabResult.completed("lawApply"),
                TabResult.failed("opinion", "TAB_FAILED"), TabResult.completed("evidence"),
                TabResult.completed("extend"));

        assertEquals(PublishDecision.KEEP_OLD, versions.evaluate("sess-1", v2.version()));
        versions.publish("sess-1", v2.version());
        assertEquals(1, versions.currentVersion("sess-1"));
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertEquals("CANDIDATE", versions.findVersion("sess-1", 2).orElseThrow().status());
    }

    @Test
    void blockedCandidateDoesNotReplacePublished() {
        publishComplete("sess-1", "fact-v1");
        ResultVersion v2 = versions.create("sess-1", "fact-v2");
        markAll(v2.version(), TabResult.completed("judgment"), TabResult.completed("lawApply"),
                TabResult.blocked("opinion"), TabResult.completed("evidence"), TabResult.completed("extend"));

        assertEquals(PublishDecision.BLOCKED, versions.evaluate("sess-1", v2.version()));
        versions.publish("sess-1", v2.version());
        assertEquals(1, versions.currentVersion("sess-1"));
        assertEquals(P11FailClosedPolicy.BLOCKED, versions.findVersion("sess-1", 2).orElseThrow().status());
        assertEquals("PUBLISHED", versions.findPublishedVersion("sess-1").orElseThrow().status());
    }

    @Test
    void targetedRegenReplacesOnlyThatTabWithSameFactRevision() {
        publishComplete("sess-1", "fact-v1");
        versions.markTabResult("sess-1", 1, "evidence", TabResult.completed("evidence", "evidence-v2"));
        assertEquals(PublishDecision.PUBLISH, versions.evaluate("sess-1", 1));
        versions.publish("sess-1", 1);

        assertEquals("evidence-v2", versions.tab("sess-1", 1, "evidence").orElseThrow().outputRef());
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertEquals("fact-v1", versions.findPublishedVersion("sess-1").orElseThrow().sourceFactRevision());
    }

    @Test
    void targetedRegenWithDifferentFactRevisionLeavesOtherTabsUntouched() {
        publishComplete("sess-1", "fact-v1");
        versions.markTabResult(
                "sess-1",
                1,
                "opinion",
                new TabResult("opinion", TabResult.COMPLETED, null, null, "fact-v99", "hijack"));
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertEquals("old-evidence", versions.tab("sess-1", 1, "evidence").orElseThrow().outputRef());
    }

    @Test
    void illegalNoDataDoesNotPublish() {
        ResultVersion v1 = versions.create("sess-1", "fact-v1");
        markAll(v1.version(), TabResult.completed("judgment"), TabResult.completed("lawApply"),
                TabResult.noData("opinion"), TabResult.completed("evidence"), TabResult.completed("extend"));
        assertEquals(PublishDecision.KEEP_OLD, versions.evaluate("sess-1", v1.version()));
        versions.publish("sess-1", v1.version());
        assertEquals(0, versions.currentVersion("sess-1"));
    }

    @Test
    void repairLockSendsNewMaterialsToNextCandidate() {
        publishComplete("sess-1", "fact-v1");
        versions.lockForRepair("sess-1", 1);
        ResultVersion next = versions.create("sess-1", "fact-v-new-upload");
        assertNotEquals(1, next.version());
        assertEquals("fact-v1", versions.findPublishedVersion("sess-1").orElseThrow().sourceFactRevision());
        versions.markTabResult("sess-1", 1, "opinion", TabResult.completed("opinion", "during-repair"));
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertFalse(versions.isRepairing("sess-1") && next.version() == 1);
        assertTrue(versions.isRepairing("sess-1"));
        versions.unlockRepair("sess-1");
        assertFalse(versions.isRepairing("sess-1"));
    }

    private void publishComplete(String sessionId, String factRevision) {
        ResultVersion created = versions.create(sessionId, factRevision);
        markAll(
                created.version(),
                TabResult.completed("judgment", "old-judgment"),
                TabResult.completed("lawApply", "old-law"),
                TabResult.completed("opinion", "old-opinion"),
                TabResult.completed("evidence", "old-evidence"),
                TabResult.completed("extend", "old-extend"));
        versions.publish(sessionId, created.version());
    }

    private void markAll(int version, TabResult... tabs) {
        for (TabResult tab : tabs) {
            versions.markTabResult("sess-1", version, tab.tabCode(), tab);
        }
    }
}
