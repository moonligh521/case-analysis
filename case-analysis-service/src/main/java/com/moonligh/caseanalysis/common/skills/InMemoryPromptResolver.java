package com.moonligh.caseanalysis.common.skills;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 发布面可刷新；同一 sessionId 钉扎首次 resolve 的快照。
 */
public final class InMemoryPromptResolver implements PromptResolver {

    private final ConcurrentHashMap<String, PromptSnapshot> published = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, PromptSnapshot>> pinnedBySession =
            new ConcurrentHashMap<>();

    public void publish(String pinKey, PromptSnapshot snapshot) {
        if (pinKey == null || pinKey.isBlank() || snapshot == null) {
            return;
        }
        published.put(pinKey, snapshot);
    }

    @Override
    public PromptSnapshot resolve(PromptResolveCommand command) {
        if (command == null) {
            throw new LegalAiException("PROMPT_INVALID", "prompt resolve command required");
        }
        String key = command.pinKey();
        PromptSnapshot live = published.get(key);
        if (live == null) {
            throw new LegalAiException("PROMPT_NOT_PUBLISHED", "no snapshot for " + key);
        }
        if (command.sessionId().isBlank()) {
            return live;
        }
        return pinnedBySession
                .computeIfAbsent(command.sessionId(), ignored -> new ConcurrentHashMap<>())
                .computeIfAbsent(key, ignored -> live);
    }
}
