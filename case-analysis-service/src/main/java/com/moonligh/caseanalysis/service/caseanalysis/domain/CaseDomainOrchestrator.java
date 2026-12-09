package com.moonligh.caseanalysis.service.caseanalysis.domain;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactSeedGuard;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** P03 后的确定性场景路由与能力编排；不新增 LLM 调用。 */
@Component
@RequiredArgsConstructor
public class CaseDomainOrchestrator {
    private final List<CaseDomainProfile> profiles;

    public void enrich(CaseOrganizeSnapshot snapshot) {
        if (snapshot == null) return;
        OrganizeFactSeedGuard.normalizeFactsAndPending(snapshot);
        List<CaseDomainProfile> matched = profiles.stream().filter(p -> p.supports(snapshot)).toList();
        List<String> types = new ArrayList<>(matched.stream().map(p -> p.type().name()).toList());
        if (matched.isEmpty()) {
            snapshot.setScenarioType(CaseDomainType.UNRESOLVED.name());
            snapshot.setScenarioTypes(List.of());
            snapshot.setScenarioConfidence(0.0d);
            snapshot.setScenarioConfirmationRequired(true);
            snapshot.setScenarioRouteReason("未能根据已确认案由路由到场景能力包，请人工确认案件场景。");
            // 场景未确认只记路由字段，不写入 pendingChecks（待确认仅放 AI 总结）
            return;
        }
        boolean mixed = matched.size() > 1;
        addEnhancementScenarios(snapshot.getCauseOfAction(), types);
        snapshot.setScenarioType((mixed ? CaseDomainType.MIXED : matched.get(0).type()).name());
        snapshot.setScenarioTypes(types);
        snapshot.setScenarioConfidence(0.95d);
        snapshot.setScenarioConfirmationRequired(mixed);
        snapshot.setScenarioRouteReason(mixed ? "同时命中多个场景能力包，请确认主争议及适用范围。" : "根据已确认案由自动路由。");
        List<com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot> slots = new ArrayList<>();
        for (CaseDomainProfile profile : matched) {
            profile.enrichOrganize(snapshot);
            slots.addAll(profile.buildElementSlots(snapshot));
        }
        snapshot.setElementSlots(slots);
    }

    public String retrievalFocus(CaseOrganizeSnapshot snapshot) {
        if (snapshot == null || snapshot.getScenarioTypes() == null) return "";
        return profiles.stream().filter(p -> snapshot.getScenarioTypes().contains(p.type().name()))
                .map(CaseDomainProfile::retrievalFocus).distinct().reduce((a, b) -> a + "；" + b).orElse("");
    }

    private static void addEnhancementScenarios(String cause, List<String> types) {
        String value = cause == null ? "" : cause;
        if (value.matches(".*(买卖|采购|购销).*")) addOnce(types, "SALE");
        if (value.matches(".*(服务合同|技术服务|咨询服务|物业服务|委托合同).*")) addOnce(types, "SERVICE");
        if (value.matches(".*(人身|生命权|健康权|身体权|医疗损害|交通事故).*")) {
            addOnce(types, "PERSONAL_INJURY");
        }
        if (value.matches(".*(场所|宾馆|商场|物业|娱乐场所|公共场所).*")) addOnce(types, "PREMISES");
    }

    private static void addOnce(List<String> values, String value) {
        if (!values.contains(value)) values.add(value);
    }
}
