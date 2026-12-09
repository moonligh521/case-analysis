package com.moonligh.caseanalysis.infra.docparse;

/**
 * 非 PDF 格式解析出的逻辑节（进入 RecognizedPage 前的草稿）。
 */
public record SectionDraft(
        String label,
        PageLayoutKind kind,
        PageRoute route,
        String text,
        PageRecognizeStatus status,
        String failReason,
        byte[] previewPng) {

    public static SectionDraft ok(String label, PageLayoutKind kind, PageRoute route, String text) {
        return new SectionDraft(label, kind, route, text == null ? "" : text, PageRecognizeStatus.SUCCESS, null, null);
    }

    public static SectionDraft unreadable(String label, PageRoute route, String reason, byte[] previewPng) {
        return new SectionDraft(
                label, PageLayoutKind.UNKNOWN, route, "", PageRecognizeStatus.UNREADABLE, reason, previewPng);
    }
}
