package com.moonligh.caseanalysis.infra.caprompt;

import com.moonligh.caseanalysis.common.skills.InMemoryPromptResolver;
import com.moonligh.caseanalysis.common.skills.PromptResolveCommand;
import com.moonligh.caseanalysis.common.skills.PromptResolver;
import com.moonligh.caseanalysis.common.skills.PromptSnapshot;
import org.springframework.stereotype.Component;

/**
 * analysis 仍注册案情模板；本适配器把已发布稿钉扎到运行中的 session。
 */
@Component
public class CatalogPromptResolver implements PromptResolver {

    private final CaseAnalysisPromptCatalog catalog;
    private final InMemoryPromptResolver pins = new InMemoryPromptResolver();

    public CatalogPromptResolver(CaseAnalysisPromptCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public PromptSnapshot resolve(PromptResolveCommand command) {
        PromptResolveCommand cmd = command == null
                ? new PromptResolveCommand("", "case_analysis", "", "", "", java.util.List.of())
                : command;
        String system = catalog.systemPrompt(
                cmd.nodeCode(), cmd.causeCode(), cmd.causeName(), cmd.overlayWorkflows());
        Long modelId = catalog.modelId(cmd.nodeCode(), cmd.causeCode(), cmd.causeName());
        PromptSnapshot live = new PromptSnapshot(
                cmd.workflowCode(),
                cmd.nodeCode(),
                "",
                Integer.toUnsignedString(system == null ? 0 : system.hashCode(), 16),
                system == null ? "" : system,
                "",
                modelId,
                null);
        pins.publish(cmd.pinKey(), live);
        return pins.resolve(cmd);
    }
}
