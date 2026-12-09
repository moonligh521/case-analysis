package com.moonligh.caseanalysis.service.caseanalysis.matter;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Matter / session / 资产归属与 ACL。
 * 不匹配一律按 not-found 处理，避免对象探测。
 */
@Component
public final class MatterAccessService {

    public static final String NOT_FOUND = "MATTER_SCOPE_MISMATCH";

    public void requireReadable(MatterRef matter, String tenantId) {
        Objects.requireNonNull(matter, "matter");
        if (tenantId == null || tenantId.isBlank() || !matter.tenantId().equals(tenantId.trim())) {
            throw notFound();
        }
        if (matter.isLegacy()) {
            // 历史只读允许；调用方禁止用 legacy 新建
            return;
        }
    }

    public void requireWritable(MatterRef matter, String tenantId) {
        requireReadable(matter, tenantId);
        if (matter.isLegacy()) {
            throw new IllegalArgumentException("禁止使用 legacy matter 新建写入");
        }
    }

    public void requireSession(MatterRef matter, CaseAnalysisSessionDocument session) {
        Objects.requireNonNull(matter, "matter");
        if (session == null) {
            throw notFound();
        }
        String sessionMatter = session.getMatterId();
        String sessionTenant = session.getTenantId();
        if (sessionTenant == null || sessionTenant.isBlank()) {
            sessionTenant = matter.tenantId();
        }
        if (!matter.tenantId().equals(sessionTenant)) {
            throw notFound();
        }
        if (sessionMatter == null || sessionMatter.isBlank()) {
            // 未回填：仅允许 legacy 兼容路径
            if (!matter.isLegacy() || !matter.matterId().equals("legacy:" + session.getSessionId())) {
                throw notFound();
            }
            return;
        }
        if (!matter.matterId().equals(sessionMatter)) {
            throw notFound();
        }
    }

    public void requireAsset(MatterRef matter, String assetMatterId, String assetTenantId) {
        requireReadable(matter, assetTenantId);
        if (assetMatterId == null || !matter.matterId().equals(assetMatterId)) {
            throw notFound();
        }
    }

    private static IllegalArgumentException notFound() {
        return new IllegalArgumentException(NOT_FOUND);
    }
}
