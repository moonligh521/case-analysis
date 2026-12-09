package com.moonligh.caseanalysis.service.caseanalysis.contract;

/** 节点出参 JSON 在 Schema 校验前的业务纠正（如 string→array）。 */
@FunctionalInterface
public interface JsonPostProcessor {

    String apply(String json) throws Exception;
}
