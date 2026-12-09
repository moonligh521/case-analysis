package com.moonligh.caseanalysis.material;

/** Material SPI 暴露的最新文件相关性决策。 */
public record MaterialSelection(
        String relevance,
        boolean excluded,
        String materialVersion) {

    public static MaterialSelection related() {
        return new MaterialSelection("RELATED", false, null);
    }
}
