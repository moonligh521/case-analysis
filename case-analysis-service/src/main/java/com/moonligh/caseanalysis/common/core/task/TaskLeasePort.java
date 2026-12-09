package com.moonligh.caseanalysis.common.core.task;

import java.time.Duration;

/**
 * 任务租约 SPI。具体持久化由应用模块实现；内存实现供单进程与测试使用。
 */
public interface TaskLeasePort {

    boolean claim(String taskId, Duration lease);

    void heartbeat(String taskId);

    void heartbeat(String taskId, Duration lease);

    void complete(String taskId);

    int recoverExpired();
}
