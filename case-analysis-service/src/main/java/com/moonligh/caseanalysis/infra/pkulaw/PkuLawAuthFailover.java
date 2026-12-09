package com.moonligh.caseanalysis.infra.pkulaw;

import java.util.List;
import lombok.extern.log4j.Log4j2;

/**
 * 北大法宝账号失败切换：每个账号先重试 1 次，仍失败再切下一账号再重试 1 次。
 */
@Log4j2
public final class PkuLawAuthFailover {

    public static final int ATTEMPTS_PER_ACCOUNT = 2;

    private PkuLawAuthFailover() {
    }

    @FunctionalInterface
    public interface Attempt<T> {
        T run(String authorization, int attemptNo);
    }

    public static <T> T call(List<String> accounts, Attempt<T> attempt) {
        if (accounts == null || accounts.isEmpty()) {
            throw new IllegalStateException("北大法宝 authorization 未配置（yml 三账号）");
        }
        RuntimeException last = null;
        for (int i = 0; i < accounts.size(); i++) {
            String auth = accounts.get(i);
            for (int n = 1; n <= ATTEMPTS_PER_ACCOUNT; n++) {
                try {
                    return attempt.run(auth, n);
                } catch (RuntimeException e) {
                    last = e;
                    if (n < ATTEMPTS_PER_ACCOUNT) {
                        log.warn("北大法宝调用失败，同账号重试一次：{}", e.getMessage());
                        continue;
                    }
                    if (i + 1 < accounts.size()) {
                        log.warn("北大法宝同账号仍失败，切换下一账号重试：{}", e.getMessage());
                        continue;
                    }
                    throw e;
                }
            }
        }
        throw last != null ? last : new IllegalStateException("北大法宝 authorization 未配置（yml 三账号）");
    }
}
