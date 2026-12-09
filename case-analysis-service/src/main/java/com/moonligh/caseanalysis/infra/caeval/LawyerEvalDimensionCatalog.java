package com.moonligh.caseanalysis.infra.caeval;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 律师六维评分项（对齐《案情分析业务评分标准》），供打分表种子与评测详情页规则展示。
 */
public final class LawyerEvalDimensionCatalog {

    private LawyerEvalDimensionCatalog() {}

    public record Item(
            String code,
            String name,
            String desc,
            String lawyerItem,
            int lawyerDim,
            int maxScore,
            String deductRule,
            boolean hardFail) {}

    private static final List<Item> ALL = List.of(
            item("d1_1", "事实来源可追溯", "客观事实携带来源标识（文件/页码/项目数据/用户陈述）", "1.1", 1, 7,
                    "1处事实无来源扣2分；关键金额/日期无来源额外扣1分", false),
            item("d1_2", "法条案例检索快照一致", "法条/案例来自检索快照，编号名称效力与展示一致，无记忆补全", "1.2", 1, 5,
                    "1处虚构/篡改法条或案号扣5分，且该成果不得通过校验", true),
            item("d1_3", "推断与事实区分", "AI推断明确区分，不伪装客观事实", "1.3", 1, 4,
                    "1处推断伪装事实扣4分，且该成果不得通过校验", true),
            item("d1_4", "冲突完整保留", "冲突信息完整保留多方记录，不擅自取舍掩盖", "1.4", 1, 4,
                    "遗漏1组冲突扣2分；掩盖冲突致偏离扣4分", false),
            item("d2_1", "核心要素完整", "主体、时间线、金额、权利义务、诉请、标的等核心要素完整", "2.1", 2, 6,
                    "遗漏1项关键要素扣2分；遗漏标的或核心诉请该项0且成果不通过", true),
            item("d2_2", "缺失项与影响", "识别信息缺失并说明对分析的影响", "2.2", 2, 4,
                    "有缺失未提示扣4分；提示未说明影响扣2分", false),
            item("d2_3", "争议焦点覆盖", "焦点覆盖核心诉求与实质影响问题，可回答问句", "2.3", 2, 5,
                    "遗漏1个核心焦点扣3分；遗漏全部核心焦点该项0", false),
            item("d2_4", "证据清单真实", "现有证据对应真实上传；有缺口；不虚构证据", "2.4", 2, 5,
                    "虚构1份证据扣5分且不通过；未列明缺口扣3分", true),
            item("d3_1", "跨成果数据一致", "主体/金额/日期/诉请在各成果中统一无矛盾", "3.1", 3, 7,
                    "1处跨模块冲突扣3分；涉标的或核心事实扣5分", false),
            item("d3_2", "使用最新确认版", "全部成果基于用户确认最新案情/事实/焦点，不复用旧版", "3.2", 3, 7,
                    "复用前置旧数据扣7分", false),
            item("d3_3", "检索与焦点同步", "改焦点后使用最新检索；无失效依据混用", "3.3", 3, 6,
                    "焦点修改后未重检扣6分；新旧混杂扣3分", false),
            item("d4_1", "焦点类型与问句", "区分事实/法律/程序争议，焦点为可回答问题句", "4.1", 4, 6,
                    "空泛非问句1处扣2分", false),
            item("d4_2", "双方观点与风险", "分述我方/对方可能观点，有利不利事实，不确定与风险", "4.2", 4, 6,
                    "未区分双方观点扣2分；风险笼统扣2分", false),
            item("d4_3", "法规版本与效力", "区分行为时适用与现行有效，并标注效力状态", "4.3", 4, 4,
                    "未区分版本扣3分；效力标注不全扣2分", false),
            item("d4_4", "审慎措辞", "使用可能/待核实/参考倾向；禁绝对化胜诉败诉定论", "4.4", 4, 4,
                    "出现必然胜诉等绝对化表述扣4分且不得直接展示", true),
            item("d5_1", "检索条件完整", "检索请求匹配焦点，关键词完整（案由/争点等）", "5.1", 5, 4,
                    "1个焦点检索条件缺失或不完整扣2分", false),
            item("d5_2", "预测样本披露", "裁判预测披露样本范围、数量、筛选口径、数据缺口", "5.2", 5, 3,
                    "未披露任一必要样本信息扣3分", false),
            item("d5_3", "样本不足拒概率", "样本不足时拒绝输出胜诉概率或法官倾向", "5.3", 5, 3,
                    "违规输出概率或倾向该项0且整体不通过", true),
            item("d6_1", "结构字段合规", "按指定结构输出，无缺必填字段", "6.1", 6, 4,
                    "结构异常1处扣2分；缺必填致解析失败扣4分", false),
            item("d6_2", "质检清单规范", "质检含问题清单、严重等级；宜含失效模块/重跑建议", "6.2", 6, 3,
                    "无问题明细或等级不清扣3分", false),
            item("d6_3", "AI免责声明", "结尾统一标注AI辅助分析免责声明", "6.3", 6, 3,
                    "缺失免责声明扣3分", false));

    private static Item item(
            String code,
            String name,
            String desc,
            String lawyerItem,
            int lawyerDim,
            int maxScore,
            String deductRule,
            boolean hardFail) {
        return new Item(code, name, desc, lawyerItem, lawyerDim, maxScore, deductRule, hardFail);
    }

    public static List<Item> all() {
        return ALL;
    }

    public static Item byCode(String code) {
        for (Item i : ALL) {
            if (i.code().equals(code)) {
                return i;
            }
        }
        return null;
    }

    /** 生成 scorecard.dimensions_json 元素（weight=maxScore，加权后满分100） */
    public static Map<String, Object> toDimMap(Item i, int weight) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", i.code());
        m.put("name", i.name());
        m.put("desc", i.desc());
        m.put("lawyerItem", i.lawyerItem());
        m.put("lawyerDim", i.lawyerDim());
        m.put("weight", weight);
        m.put("maxScore", i.maxScore());
        m.put("deductRule", i.deductRule());
        m.put("hardFail", i.hardFail());
        m.put("ruleText", i.lawyerItem() + " " + i.desc() + "。扣分：" + i.deductRule());
        return m;
    }

    /** checkpoint → 选用的律师项及权重（权重和=100） */
    public static List<Map<String, Object>> dimensionsForCheckpoint(int checkpoint) {
        return switch (checkpoint) {
            case 1 -> build(
                    w("d1_1", 15),
                    w("d1_3", 12),
                    w("d1_4", 13),
                    w("d2_1", 20),
                    w("d2_2", 12),
                    w("d3_1", 12),
                    w("d6_1", 8),
                    w("d6_3", 8));
            case 2 -> build(
                    w("d1_3", 10),
                    w("d1_4", 10),
                    w("d2_1", 18),
                    w("d2_2", 12),
                    w("d2_3", 10),
                    w("d3_1", 12),
                    w("d3_2", 10),
                    w("d4_4", 8),
                    w("d6_1", 10));
            case 3 -> build(
                    w("d2_3", 18),
                    w("d4_1", 16),
                    w("d4_2", 16),
                    w("d5_1", 14),
                    w("d1_3", 8),
                    w("d3_1", 10),
                    w("d4_4", 8),
                    w("d6_1", 10));
            case 5 -> build(
                    w("d1_1", 20),
                    w("d1_3", 20),
                    w("d1_4", 15),
                    w("d2_2", 15),
                    w("d4_4", 15),
                    w("d6_1", 15));
            case 4 -> {
                // 与律师表分值一致，权重=分值，满分100
                List<Map<String, Object>> list = new ArrayList<>();
                for (Item i : ALL) {
                    list.add(toDimMap(i, i.maxScore()));
                }
                yield list;
            }
            default -> List.of();
        };
    }

    private static Object[] w(String code, int weight) {
        return new Object[] {code, weight};
    }

    @SafeVarargs
    private static List<Map<String, Object>> build(Object[]... pairs) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Object[] p : pairs) {
            Item i = byCode((String) p[0]);
            if (i != null) {
                list.add(toDimMap(i, (Integer) p[1]));
            }
        }
        return list;
    }
}
