package com.moonligh.caseanalysis.common.model;

public interface AiModelGateway {

    ModelCallResult call(ModelCallRequest request, ModelCallOptions options);

    default ModelCallResult call(ModelCallRequest request) {
        return call(request, ModelCallOptions.defaults());
    }
}
