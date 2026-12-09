package com.moonligh.caseanalysis.common.model;

import java.time.Duration;

public record ModelCallOptions(Duration timeout, String cancellationKey) {

    public static ModelCallOptions defaults() {
        return of(ModelPolicy.DEFAULT_TIMEOUT, null);
    }

    public static ModelCallOptions of(Duration timeout, String cancellationKey) {
        return new ModelCallOptions(timeout == null ? ModelPolicy.DEFAULT_TIMEOUT : timeout, cancellationKey);
    }
}
