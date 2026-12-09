package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 注册 P01–P11 {@link NodeQualityEvaluator}，启动时断言齐全。 */
@Component
public class NodeQualityEvaluatorRegistry {

    private static final List<String> REQUIRED =
            List.of("P01", "P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11");

    private final Map<String, NodeQualityEvaluator> byCode;

    public NodeQualityEvaluatorRegistry(List<NodeQualityEvaluator> all) {
        byCode = all == null
                ? Map.of()
                : all.stream()
                        .collect(Collectors.toMap(
                                NodeQualityEvaluator::nodeCode, e -> e, (a, b) -> a));
        for (String n : REQUIRED) {
            if (!byCode.containsKey(n)) {
                throw new IllegalStateException("Missing NodeQualityEvaluator for " + n);
            }
        }
    }

    public NodeQualityEvaluator require(String nodeCode) {
        NodeQualityEvaluator evaluator = byCode.get(nodeCode);
        if (evaluator == null) {
            throw new IllegalArgumentException("No NodeQualityEvaluator for " + nodeCode);
        }
        return evaluator;
    }

    public boolean has(String nodeCode) {
        return byCode.containsKey(nodeCode);
    }
}
