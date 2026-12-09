package com.moonligh.caseanalysis.service.caseanalysis.quality;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.case-analysis.quality")
public class QualityEnforcementProperties {

    /**
     * OBSERVE（默认）只记分不阻断管线；BLOCK 在质量未通过时阻断依赖节点。
     * <p>上线保持 OBSERVE soak 至少一周后再按案由切 BLOCK；回滚：改回 OBSERVE。
     */
    private QualityEnforcementMode enforcementMode = QualityEnforcementMode.OBSERVE;

    public QualityEnforcementMode mode() {
        return enforcementMode == null ? QualityEnforcementMode.OBSERVE : enforcementMode;
    }
}
