package com.moonligh.caseanalysis.domain.caseanalysis.matter;

/** 案件/项目工作空间引用。sessionId 不可替代 matterId。 */
public record MatterRef(String tenantId, String matterId) {
    public MatterRef {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId 不能为空");
        }
        if (matterId == null || matterId.isBlank()) {
            throw new IllegalArgumentException("matterId 不能为空");
        }
        if (matterId.startsWith("legacy:") == false && matterId.length() < 4) {
            throw new IllegalArgumentException("matterId 非法");
        }
        tenantId = tenantId.trim();
        matterId = matterId.trim();
    }

    public static MatterRef of(String tenantId, String matterId) {
        return new MatterRef(tenantId, matterId);
    }

    /** 历史会话兼容只读回填；新写入禁止使用。 */
    public static MatterRef legacy(String tenantId, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return new MatterRef(tenantId, "legacy:" + sessionId.trim());
    }

    public boolean isLegacy() {
        return matterId.startsWith("legacy:");
    }
}
