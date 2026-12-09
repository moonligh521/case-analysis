package com.moonligh.caseanalysis.infra.llmusage;

/**
 * token 明细上报口。实现必须是非阻塞的：调用方在业务线程上。
 */
public interface LlmUsageRecorder {

    /**
     * 上报一条明细。禁止抛异常、禁止阻塞——埋点是旁路，不得影响主链。
     */
    void record(LlmUsageRecord record);
}
