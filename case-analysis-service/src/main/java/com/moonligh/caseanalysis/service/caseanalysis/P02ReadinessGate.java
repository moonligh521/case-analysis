package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import org.springframework.stereotype.Component;

/** P03 前置门禁；不把缺少预期证据升级为 P01/P02 失败。 */
@Component
public class P02ReadinessGate {

    private final StandaloneInputPackValidator validator;

    public P02ReadinessGate(StandaloneInputPackValidator validator) {
        this.validator = java.util.Objects.requireNonNull(validator, "validator");
    }

    public void validate(StandaloneInputPack pack) {
        validator.validate(pack);
    }
}
