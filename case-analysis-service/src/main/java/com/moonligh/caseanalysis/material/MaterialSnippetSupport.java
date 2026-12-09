package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.infra.docparse.CriticalSnippetHelper;

/** analysis 摘要窗口入口。实现仍在 P01，调用方不得 import docparse。 */
public final class MaterialSnippetSupport {

    private MaterialSnippetSupport() {}

    public static String summarizePreferCritical(String text, int max) {
        return CriticalSnippetHelper.summarizePreferCritical(text, max);
    }

    public static boolean isThinCompact(String compactText, int minChars) {
        return com.moonligh.caseanalysis.infra.docparse.MaterialKeyFactsQuality.isThinCompact(compactText, minChars);
    }
}
