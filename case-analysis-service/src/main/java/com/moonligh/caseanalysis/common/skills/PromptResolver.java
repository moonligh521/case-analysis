package com.moonligh.caseanalysis.common.skills;

public interface PromptResolver {

    PromptSnapshot resolve(PromptResolveCommand command);
}
