package com.moonligh.caseanalysis.analysis;

import java.util.List;

/** 节点专属、受预算约束的编译结果。分片键在不可裁剪字段超预算时出现。 */
public record CompiledTabContext(
        String tabCode,
        String payload,
        ContextManifest manifest,
        List<String> shardKeys) {

    public CompiledTabContext {
        shardKeys = shardKeys == null ? List.of() : List.copyOf(shardKeys);
        payload = payload == null ? "" : payload;
    }
}
