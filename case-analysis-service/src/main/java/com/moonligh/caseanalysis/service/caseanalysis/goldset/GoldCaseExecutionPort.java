package com.moonligh.caseanalysis.service.caseanalysis.goldset;

/** Executes frozen case input and returns production-derived canonical output. */
@FunctionalInterface
public interface GoldCaseExecutionPort {
    GoldCaseActualSnapshot execute(GoldCaseInput input);
}
