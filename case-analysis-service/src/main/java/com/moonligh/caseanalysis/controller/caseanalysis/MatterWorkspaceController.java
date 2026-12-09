package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.matter.MatterAccessService;
import com.moonligh.caseanalysis.service.caseanalysis.matter.MatterWorkspaceService;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Matter 工作空间与只读覆盖/契约查询。不匹配一律 not-found。
 */
@RestController
@RequestMapping("/legal-ai/v1/matters")
@RequiredArgsConstructor
public class MatterWorkspaceController {

    private final MatterWorkspaceService matters;
    private final MatterAccessService access;
    private final CaseAnalysisSessionRepository sessions;

    @PostMapping
    public Map<String, Object> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @RequestBody(required = false) Map<String, String> body) {
        String tenant = firstNonBlank(tenantHeader, "demo-tenant");
        String title = body == null ? "" : body.getOrDefault("title", "");
        var created = matters.create(tenant, title);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", created.tenantId());
        out.put("matterId", created.matterId());
        out.put("title", created.title());
        return out;
    }

    @PostMapping("/{matterId}/analysis/sessions")
    public Map<String, Object> createSession(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @PathVariable String matterId) {
        String tenant = firstNonBlank(tenantHeader, "demo-tenant");
        matters.require(tenant, matterId);
        String sessionId = sessions.create();
        CaseAnalysisSessionDocument doc = sessions.findById(sessionId).orElseThrow();
        doc.setTenantId(tenant);
        doc.setMatterId(matterId);
        sessions.update(doc);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", tenant);
        out.put("matterId", matterId);
        out.put("sessionId", sessionId);
        return out;
    }

    @GetMapping("/{matterId}/analysis/sessions/{sessionId}")
    public Map<String, Object> session(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @PathVariable String matterId,
            @PathVariable String sessionId) {
        CaseAnalysisSessionDocument doc = requireScoped(tenantHeader, matterId, sessionId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", doc.getSessionId());
        out.put("matterId", doc.getMatterId());
        out.put("tenantId", doc.getTenantId());
        out.put("publishable", doc.getPublishable());
        out.put("blockedCode", doc.getBlockedCode());
        return out;
    }

    @GetMapping("/{matterId}/analysis/sessions/{sessionId}/evidence")
    public Object evidence(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @PathVariable String matterId,
            @PathVariable String sessionId) {
        CaseAnalysisSessionDocument doc = requireScoped(tenantHeader, matterId, sessionId);
        return doc.getFactCoverageReport();
    }

    @GetMapping("/{matterId}/analysis/sessions/{sessionId}/claim-contracts")
    public Object claimContracts(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @PathVariable String matterId,
            @PathVariable String sessionId) {
        CaseAnalysisSessionDocument doc = requireScoped(tenantHeader, matterId, sessionId);
        return doc.getClaimSupportContracts() == null ? java.util.List.of() : doc.getClaimSupportContracts();
    }

    @GetMapping("/{matterId}/analysis/sessions/{sessionId}/publication-snapshot")
    public Map<String, Object> publicationSnapshot(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @PathVariable String matterId,
            @PathVariable String sessionId) {
        CaseAnalysisSessionDocument doc = requireScoped(tenantHeader, matterId, sessionId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", doc.getSessionId());
        out.put("matterId", doc.getMatterId());
        out.put("publishable", Boolean.TRUE.equals(doc.getPublishable()));
        out.put("publishStatus", doc.getPublishStatus());
        out.put("blockedCode", doc.getBlockedCode());
        return out;
    }

    private CaseAnalysisSessionDocument requireScoped(String tenantHeader, String matterId, String sessionId) {
        String tenant = firstNonBlank(tenantHeader, "demo-tenant");
        MatterRef matter = MatterRef.of(tenant, matterId);
        CaseAnalysisSessionDocument doc = sessions.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException(MatterAccessService.NOT_FOUND));
        access.requireSession(matter, doc);
        return doc;
    }

    private static String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
