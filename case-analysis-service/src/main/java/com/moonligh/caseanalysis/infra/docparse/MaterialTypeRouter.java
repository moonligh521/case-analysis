package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptNodes;
import java.util.Locale;
import org.springframework.util.StringUtils;

/** 材料类型轻量路由：决定专用提示词与候选窗主题。 */
final class MaterialTypeRouter {

    enum MaterialType {
        CONTRACT,
        ACCEPTANCE,
        RECONCILIATION,
        OTHER
    }

    private MaterialTypeRouter() {}

    static MaterialType classify(String fileName, String confirmedText) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String head = StringUtils.hasText(confirmedText)
                ? confirmedText.substring(0, Math.min(confirmedText.length(), 2500))
                : "";
        // 文件名优先：验收单/催款表等标题明确
        if (name.contains("验收")
                || name.contains("到货单")) {
            return MaterialType.ACCEPTANCE;
        }
        if (name.contains("催款")
                || name.contains("对账")
                || name.endsWith(".xlsx")
                || name.endsWith(".xls")) {
            return MaterialType.RECONCILIATION;
        }
        if (name.contains("合同") || name.contains("协议")) {
            return MaterialType.CONTRACT;
        }
        // 正文：合同关键词优先于叙述中的「验收」，避免案情介绍被误判为验收单
        if (head.contains("采购合同")
                || head.contains("本合同")
                || head.contains("合同书")
                || (head.contains("甲") && head.contains("乙") && head.contains("合同"))) {
            return MaterialType.CONTRACT;
        }
        if (head.contains("验收单")
                || head.contains("到货验收")
                || head.contains("竣工验收")
                || head.contains("对账")
                || head.contains("催款")) {
            if (head.contains("对账") || head.contains("催款")) {
                return MaterialType.RECONCILIATION;
            }
            return MaterialType.ACCEPTANCE;
        }
        return MaterialType.OTHER;
    }

    static String extractFocus(MaterialType type) {
        return switch (type) {
            case CONTRACT ->
                    "主体与角色；合同总价与分期金额；付款节点/条件；交付；验收性质；质保起算与期限；违约/解除/争议；签章日期";
            case ACCEPTANCE ->
                    "验收主体；验收日期；到货验收或竣工验收性质；合格/不合格结论；与合同批次或金额相关的记载";
            case RECONCILIATION -> "欠款/应付金额；对账期间；已付与未付；例外备注；交易对方名称";
            case OTHER -> "主体；金额；日期；可证明或反驳诉请的关键事实";
        };
    }

    static String systemAlias(MaterialType type) {
        return type == MaterialType.CONTRACT
                ? CaseAnalysisPromptNodes.MAT_KEY_FACTS_CONTRACT
                : CaseAnalysisPromptNodes.MAT_KEY_FACTS;
    }
}
