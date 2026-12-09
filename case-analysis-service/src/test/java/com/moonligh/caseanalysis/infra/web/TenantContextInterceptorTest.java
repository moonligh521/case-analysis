package com.moonligh.caseanalysis.infra.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.common.core.context.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TenantContextInterceptorTest {

    private final TenantContextInterceptor interceptor = new TenantContextInterceptor();

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void copiesHeadersIntoTenantContextAndClearsAfterCompletion() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-Id", "demo-tenant");
        request.addHeader("X-User-Id", "demo-user");
        request.addHeader("X-Trace-Id", "trace-1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        interceptor.preHandle(request, response, new Object());
        assertEquals("demo-tenant", TenantContext.current().tenantId());
        assertEquals("demo-user", TenantContext.current().userId());
        assertEquals("trace-1", TenantContext.current().traceId());

        interceptor.afterCompletion(request, response, new Object(), null);
        assertNull(TenantContext.current().tenantId());
    }
}
