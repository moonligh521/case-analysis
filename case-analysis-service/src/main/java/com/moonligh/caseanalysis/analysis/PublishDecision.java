package com.moonligh.caseanalysis.analysis;

/** 整版发布裁决。失败或阻断不得覆盖旧 PUBLISHED。 */
public enum PublishDecision {
    PUBLISH,
    KEEP_OLD,
    WAIT,
    BLOCKED
}
