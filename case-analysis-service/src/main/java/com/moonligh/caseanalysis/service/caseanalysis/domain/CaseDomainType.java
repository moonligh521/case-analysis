package com.moonligh.caseanalysis.service.caseanalysis.domain;

/** 可扩展案件场景类型；新增场景只需新增 Profile，不复制主流程。 */
public enum CaseDomainType {
    CONTRACT, TORT, MIXED, UNRESOLVED
}
