package com.moonligh.caseanalysis.infra.web;

import com.moonligh.caseanalysis.common.core.context.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 把已认证请求的租户/用户/追踪写入 {@link TenantContext}；不改变鉴权结果。
 */
@Component
public class TenantContextInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String tenant = first(request.getHeader("X-Tenant-Id"), attr(request, "demoTenant"));
        String user = first(request.getHeader("X-User-Id"), attr(request, "demoUser"));
        String trace = request.getHeader("X-Trace-Id");
        TenantContext.open(new TenantContext.Snapshot(tenant, user, trace, null, null));
        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        TenantContext.clear();
    }

    private static String attr(HttpServletRequest request, String name) {
        Object value = request.getAttribute(name);
        return value == null ? null : String.valueOf(value);
    }

    private static String first(String primary, String fallback) {
        return StringUtils.hasText(primary) ? primary : fallback;
    }
}
