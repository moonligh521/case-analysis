package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TortScenarioCapability extends AbstractScenarioCapability {
    @Override public String code() { return "TORT"; }
    @Override public boolean matches(CaseKnowledgeGraph g) {
        String s = source(g); return s.contains("侵权") || s.contains("事故") || s.contains("受伤") || s.contains("产品责任") || s.contains("损害");
    }
    @Override public List<String> promptOverlays(String nodeCode) { return List.of("WF_OVERLAY_TORT"); }
    @Override public List<String> retrievalFocus(CaseKnowledgeGraph g) { return List.of("侵权行为", "损害", "因果关系", "过错", "责任主体", "赔偿范围"); }
    @Override public void enrich(CaseKnowledgeGraph g) {
        addElement(g, code(), "侵权行为", "侵权行为不明时，不得直接认定责任。", "碰撞", "殴打", "事故", "损坏", "伤害");
        addElement(g, code(), "损害结果", "损害结果及范围不明时，赔偿项目只能初步评估。", "受伤", "医疗", "维修", "死亡", "损失");
        addElement(g, code(), "因果关系", "因果关系缺少鉴定或其他依据时，结论必须保留条件。", "导致", "造成", "鉴定", "因果");
        addElement(g, code(), "过错与责任主体", "过错及责任主体不明时，不能直接确定承担比例。", "过错", "责任", "车主", "平台", "雇主", "管理人");
    }
}
