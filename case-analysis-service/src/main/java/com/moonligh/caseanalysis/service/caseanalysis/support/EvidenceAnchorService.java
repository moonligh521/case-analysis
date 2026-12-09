package com.moonligh.caseanalysis.service.caseanalysis.support;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.service.caseanalysis.matter.MatterAccessService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** 将解析/OCR 块落为页/段锚点。 */
@Component
public class EvidenceAnchorService {

    private final MatterAccessService access = new MatterAccessService();
    private final List<EvidenceAnchor> stored = new ArrayList<>();

    public EvidenceAnchor anchor(MatterRef matter, String tenantId, EvidenceAnchor incoming) {
        access.requireWritable(matter, tenantId);
        if (incoming == null) {
            throw new IllegalArgumentException("anchor 不能为空");
        }
        EvidenceAnchor saved = incoming;
        stored.add(saved);
        return saved;
    }

    public List<EvidenceAnchor> list() {
        return List.copyOf(stored);
    }

    public static EvidenceAnchor of(String assetId, String version, String hash, int pageNo) {
        return new EvidenceAnchor(
                assetId == null || assetId.isBlank() ? "asset-" + UUID.randomUUID() : assetId,
                version == null ? "1" : version,
                hash,
                pageNo,
                "b-" + pageNo,
                0,
                0);
    }
}
