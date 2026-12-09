package com.moonligh.caseanalysis.common.skills;

import java.util.List;

public record PromptWorkflow(String code, List<String> nodeCodes) {

    public PromptWorkflow {
        code = code == null ? "" : code;
        nodeCodes = nodeCodes == null ? List.of() : List.copyOf(nodeCodes);
    }
}
