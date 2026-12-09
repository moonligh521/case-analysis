package com.moonligh.caseanalysis.service.caseanalysis.quality;

/** P06–P10 成果 Tab，与 {@link com.moonligh.caseanalysis.analysis.ResultTabContextCatalog} 键一致。 */
public enum ResultTab {
    P06,
    P07,
    P08,
    P09,
    P10;

    public String code() {
        return name();
    }

    public static ResultTab fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("result tab code blank");
        }
        return ResultTab.valueOf(code.trim().toUpperCase());
    }
}
