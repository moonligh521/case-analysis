package com.moonligh.caseanalysis.analysis;

/** P06–P10 节点专属上下文策略。超预算时分片，不得静默删除不可裁剪事实。 */
public interface TabContextPolicy {

    String tabCode();

    CompiledTabContext compile(TabContextInput input);

    ContextManifest validate(CompiledTabContext compiled);
}
