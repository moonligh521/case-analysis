package com.moonligh.caseanalysis.common.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class InMemoryPromptResolverTest {

    @Test
    void runningSessionKeepsStartupSnapshotAfterPublish() {
        InMemoryPromptResolver resolver = new InMemoryPromptResolver();
        PromptResolveCommand cmd = new PromptResolveCommand(
                "sess-1", "case_analysis", "P08", "CONTRACT", "买卖", List.of());
        PromptSnapshot boot = snap("v1", "old-system");
        resolver.publish(cmd.pinKey(), boot);

        PromptSnapshot first = resolver.resolve(cmd);
        resolver.publish(cmd.pinKey(), snap("v2", "new-system"));
        PromptSnapshot stillPinned = resolver.resolve(cmd);

        assertEquals("old-system", first.systemPrompt());
        assertEquals("old-system", stillPinned.systemPrompt());
        assertEquals("v1", stillPinned.versionNo());
    }

    @Test
    void newSessionSeesRefreshedSnapshot() {
        InMemoryPromptResolver resolver = new InMemoryPromptResolver();
        PromptResolveCommand firstSession = new PromptResolveCommand(
                "sess-old", "case_analysis", "P08", "CONTRACT", "买卖", List.of());
        resolver.publish(firstSession.pinKey(), snap("v1", "old-system"));
        resolver.resolve(firstSession);

        resolver.publish(firstSession.pinKey(), snap("v2", "new-system"));
        PromptSnapshot fresh = resolver.resolve(new PromptResolveCommand(
                "sess-new", "case_analysis", "P08", "CONTRACT", "买卖", List.of()));

        assertEquals("new-system", fresh.systemPrompt());
        assertEquals("v2", fresh.versionNo());
        assertNotEquals("old-system", fresh.systemPrompt());
    }

    @Test
    void blankSessionAlwaysReadsLiveSnapshot() {
        InMemoryPromptResolver resolver = new InMemoryPromptResolver();
        PromptResolveCommand cmd = new PromptResolveCommand(
                "", "case_analysis", "P03", "", "", List.of());
        resolver.publish(cmd.pinKey(), snap("v1", "a"));
        resolver.resolve(cmd);
        resolver.publish(cmd.pinKey(), snap("v2", "b"));
        assertEquals("b", resolver.resolve(cmd).systemPrompt());
    }

    private static PromptSnapshot snap(String version, String system) {
        return new PromptSnapshot(
                "case_analysis", "P08", version, version + "-hash", system, "", 1L, Instant.parse("2026-09-02T00:00:00Z"));
    }
}
