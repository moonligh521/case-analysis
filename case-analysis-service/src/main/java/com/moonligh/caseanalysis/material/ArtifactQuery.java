package com.moonligh.caseanalysis.material;

public record ArtifactQuery(boolean confirmedOnly) {

    public static ArtifactQuery all() {
        return new ArtifactQuery(false);
    }

    public static ArtifactQuery confirmed() {
        return new ArtifactQuery(true);
    }
}
