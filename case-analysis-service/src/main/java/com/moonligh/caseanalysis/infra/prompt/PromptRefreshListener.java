package com.moonligh.caseanalysis.infra.prompt;

import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Nacos 提示词变更时打日志，便于确认热更新已生效。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class PromptRefreshListener {

    private final PromptCatalog promptCatalog;

    @EventListener
    public void onEnvironmentChange(EnvironmentChangeEvent event) {
        Set<String> keys = event.getKeys();
        if (keys == null || keys.isEmpty()) {
            return;
        }
        boolean promptTouched = keys.stream().anyMatch(k -> k != null && k.startsWith("legal-ai.prompts"));
        if (!promptTouched) {
            return;
        }
        log.info("Nacos/环境刷新已更新提示词，version={}, keys={}", promptCatalog.currentVersion(), keys);
    }
}
