package com.moonligh.caseanalysis.controller.platform;

import com.moonligh.consult.framework.runtime.governance.CreateBundleCommand;
import com.moonligh.consult.framework.runtime.governance.ReleaseApproval;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundle;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import com.moonligh.consult.framework.runtime.governance.RolloutRule;
import com.moonligh.consult.framework.runtime.governance.VersionRef;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * ReleaseBundle 审批发版主链（create → submit → approve×2 → publish）。
 * components 可携带 prompt/规则 VersionRef，冻结后由 Run 旁路记录；Prompt 正文仍由案情 Catalog JDBC 解析。
 */
@RestController
@RequestMapping("/legal-ai/admin/platform/release-bundles")
@RequiredArgsConstructor
public class LegalAiReleaseBundleAdminController {

    private final ReleaseGovernancePort releaseGovernancePort;

    @PostMapping
    public ReleaseBundle create(@RequestBody CreateBundleRequest body) {
        Map<String, VersionRef> components = new LinkedHashMap<>();
        if (body.components() != null) {
            body.components().forEach((key, ref) -> {
                if (ref == null) {
                    return;
                }
                String component = StringUtils.hasText(ref.component()) ? ref.component() : key;
                components.put(key, new VersionRef(component, ref.version(), ref.hash()));
            });
        }
        return releaseGovernancePort.create(new CreateBundleCommand(
                blankToDefault(body.tenantId(), "demo-tenant"),
                requireText(body.capabilityCode(), "capabilityCode"),
                requireText(body.version(), "version"),
                components,
                body.evaluationReportRef(),
                body.evaluationReportHash()));
    }

    @PostMapping("/{bundleId}/submit")
    public ReleaseBundle submit(@PathVariable String bundleId) {
        return releaseGovernancePort.submitForReview(bundleId);
    }

    @PostMapping("/{bundleId}/approve")
    public ReleaseApproval approve(@PathVariable String bundleId, @RequestBody ApproveRequest body) {
        return releaseGovernancePort.approve(
                bundleId,
                requireText(body.reviewer(), "reviewer"),
                body.reportHash(),
                body.reason());
    }

    @PostMapping("/{bundleId}/reject")
    public ReleaseBundle reject(@PathVariable String bundleId, @RequestBody RejectRequest body) {
        return releaseGovernancePort.reject(
                bundleId, requireText(body.reviewer(), "reviewer"), body.reason());
    }

    @PostMapping("/{bundleId}/canary")
    public ReleaseBundle startCanary(@PathVariable String bundleId, @RequestBody CanaryRequest body) {
        java.util.Set<String> whitelist =
                body.whitelist() == null ? java.util.Set.of() : new java.util.LinkedHashSet<>(body.whitelist());
        RolloutRule rule = new RolloutRule(
                body.ruleId(),
                bundleId,
                requireText(body.capabilityCode(), "capabilityCode"),
                body.percent() == null ? 0 : body.percent(),
                whitelist,
                body.status());
        return releaseGovernancePort.startCanary(bundleId, rule);
    }

    @PostMapping("/{bundleId}/publish")
    public ReleaseBundle publish(@PathVariable String bundleId) {
        return releaseGovernancePort.publish(bundleId);
    }

    @PostMapping("/{bundleId}/suspend")
    public ReleaseBundle suspend(@PathVariable String bundleId, @RequestBody SuspendRequest body) {
        return releaseGovernancePort.suspend(bundleId, body == null ? null : body.reason());
    }

    @PostMapping("/{bundleId}/rollback")
    public ReleaseBundle rollback(@PathVariable String bundleId) {
        return releaseGovernancePort.rollback(bundleId);
    }

    @GetMapping("/{bundleId}")
    public Map<String, Object> get(@PathVariable String bundleId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("bundle", releaseGovernancePort.findById(bundleId).orElse(null));
        out.put("approvals", releaseGovernancePort.approvals(bundleId));
        return out;
    }

    private static String requireText(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
        return value.trim();
    }

    private static String blankToDefault(String value, String fallback) {
        return StringUtils.hasText(value) ? value.trim() : fallback;
    }

    public record CreateBundleRequest(
            String tenantId,
            String capabilityCode,
            String version,
            Map<String, VersionRef> components,
            String evaluationReportRef,
            String evaluationReportHash) {}

    public record ApproveRequest(String reviewer, String reportHash, String reason) {}

    public record RejectRequest(String reviewer, String reason) {}

    public record SuspendRequest(String reason) {}

    public record CanaryRequest(
            String ruleId,
            String capabilityCode,
            Integer percent,
            List<String> whitelist,
            String status) {}
}
