package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PkuLawAuthFailoverTest {

    @Test
    void retriesOnceThenSwitchesToNextAccount() {
        List<String> seen = new ArrayList<>();
        AtomicInteger n = new AtomicInteger();
        String ok = PkuLawAuthFailover.call(List.of("A", "B", "C"), (auth, attempt) -> {
            seen.add(auth + ":" + attempt);
            if (n.incrementAndGet() < 5) {
                throw new IllegalStateException("fail-" + n.get());
            }
            return "ok";
        });
        assertEquals("ok", ok);
        assertEquals(List.of("A:1", "A:2", "B:1", "B:2", "C:1"), seen);
    }

    @Test
    void exhaustedThreeAccountsThrowsLastError() {
        AtomicInteger n = new AtomicInteger();
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> PkuLawAuthFailover.call(List.of("A", "B", "C"), (auth, attempt) -> {
                    throw new IllegalStateException("fail-" + n.incrementAndGet() + "-" + auth + attempt);
                }));
        assertEquals("fail-6-C2", ex.getMessage());
        assertEquals(6, n.get());
    }

    @Test
    void propertiesKeepThreeAccountsWithNewestFirst() {
        PkuLawProperties p = new PkuLawProperties();
        p.setAuthorization("Bearer newest");
        p.setAuthorizationFallback("Bearer old-1");
        p.setAuthorizationFallback2("Bearer old-2");
        assertEquals(
                List.of("Bearer newest", "Bearer old-1", "Bearer old-2"),
                p.authorizationChain());
    }
}
