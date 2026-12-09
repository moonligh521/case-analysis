package com.moonligh.caseanalysis.common.model;

/**
 * 用量事件上报口。实现必须非阻塞，且不得影响主链。
 */
public interface ModelUsageRecorder {

    void record(ModelUsageEvent event);
}
