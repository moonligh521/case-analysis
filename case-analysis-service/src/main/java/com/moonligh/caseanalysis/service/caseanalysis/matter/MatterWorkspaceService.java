package com.moonligh.caseanalysis.service.caseanalysis.matter;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 工作空间登记。新写入禁止 legacy matter。 */
@Component
public class MatterWorkspaceService {

    public record MatterView(String tenantId, String matterId, String title, Instant createdAt) {}

    private final ConcurrentHashMap<String, MatterView> matters = new ConcurrentHashMap<>();
    private final MatterAccessService access = new MatterAccessService();

    public MatterView create(String tenantId, String title) {
        String tenant = StringUtils.hasText(tenantId) ? tenantId.trim() : "demo-tenant";
        String matterId = "matter-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        MatterRef ref = MatterRef.of(tenant, matterId);
        access.requireWritable(ref, tenant);
        MatterView view = new MatterView(tenant, matterId, title == null ? "" : title, Instant.now());
        matters.put(key(ref), view);
        return view;
    }

    public MatterView require(String tenantId, String matterId) {
        MatterRef ref = MatterRef.of(tenantId, matterId);
        access.requireReadable(ref, tenantId);
        MatterView view = matters.get(key(ref));
        if (view == null) {
            throw new IllegalArgumentException(MatterAccessService.NOT_FOUND);
        }
        return view;
    }

    private static String key(MatterRef ref) {
        return ref.tenantId() + ":" + ref.matterId();
    }

    public Map<String, MatterView> snapshot() {
        return Map.copyOf(matters);
    }
}
