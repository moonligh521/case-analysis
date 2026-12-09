package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 将关键片段反查到 page / element / chunk（P0 EvidenceSource）。
 */
public final class EvidenceSourceLinker {

    private static final Pattern AMOUNT_TOKEN =
            Pattern.compile("\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?\\s*元|\\d{4,7}\\s*元");
    private static final Pattern DATE_TOKEN =
            Pattern.compile("\\d{4}[-/年]\\d{1,2}[-/月]\\d{1,2}日?");

    private EvidenceSourceLinker() {}

    public static void attach(
            List<AttachmentCriticalSnippet> snippets, String attachmentId, RecognitionResult recognition) {
        if (snippets == null || snippets.isEmpty() || recognition == null) {
            return;
        }
        for (AttachmentCriticalSnippet snip : snippets) {
            if (snip == null || !StringUtils.hasText(snip.getText())) {
                continue;
            }
            if (snip.getSource() != null
                    && (StringUtils.hasText(snip.getSource().getElementId())
                            || StringUtils.hasText(snip.getSource().getChunkId())
                            || snip.getSource().getPageNo() != null)) {
                continue;
            }
            LinkHit hit = locate(snip.getText(), recognition);
            EvidenceSource src = new EvidenceSource();
            src.setAttachmentId(attachmentId);
            if (hit != null) {
                src.setPageNo(hit.pageNo());
                src.setElementId(hit.elementId());
                src.setChunkId(hit.chunkId());
                src.setBlockId(hit.blockId());
                src.setBbox(hit.bbox());
                src.setRawText(hit.rawText());
                src.setTextHash(hit.textHash());
                src.setLocationType(hit.locationType());
                src.setEngine(hit.engine());
                src.setModelVersion(hit.modelVersion());
                src.setEvidenceType(hit.evidenceType());
                snip.setPage(hit.pageNo());
                if (StringUtils.hasText(hit.recognitionQuality())) {
                    snip.setRecognitionQuality(hit.recognitionQuality());
                }
            } else {
                src.setEvidenceType("UNKNOWN");
            }
            snip.setSource(src);
            if (!StringUtils.hasText(snip.getRecognitionQuality())) {
                snip.setRecognitionQuality("UNKNOWN");
            }
            if (!StringUtils.hasText(snip.getVerificationStatus())) {
                snip.setVerificationStatus("UNVERIFIED");
            }
        }
    }

    private static LinkHit locate(String snippetText, RecognitionResult recognition) {
        List<String> probes = buildProbes(snippetText);
        if (probes.isEmpty()) {
            return null;
        }

        if (recognition.getBlocks() != null) {
            for (OcrTextBlock b : recognition.getBlocks()) {
                if (b == null || !containsAny(b.getNormalizedText(), probes) && !containsAny(b.getRawText(), probes)) {
                    continue;
                }
                return new LinkHit(b.getPageNo(), null, null, b.getBlockId(), "BLOCK",
                        qualityForPage(recognition, b.getPageNo()), b.getBbox(), b.getRawText(), b.getTextHash(),
                        "EXACT_BLOCK", b.getEngine(), b.getModel());
            }
        }

        if (recognition.getElements() != null) {
            for (PageElement e : recognition.getElements()) {
                if (e == null) {
                    continue;
                }
                String payload = StringUtils.hasText(e.getTableMarkdown()) ? e.getTableMarkdown() : e.getText();
                if (!containsAny(payload, probes)) {
                    continue;
                }
                String et = e.getKind() == null
                        ? "ELEMENT"
                        : (e.getKind() == PageLayoutKind.TABLE
                                ? "TABLE"
                                : (e.getKind() == PageLayoutKind.FORM_RECEIPT ? "FORM" : e.getKind().name()));
                return new LinkHit(e.getPageNo(), e.getElementId(), null, null, et,
                        qualityForPage(recognition, e.getPageNo()), toBox(e), payload, null,
                        "EXACT_ELEMENT", null, null);
            }
        }

        if (recognition.getChunks() != null) {
            for (MaterialChunk c : recognition.getChunks()) {
                if (c == null || !containsAny(c.getText(), probes)) {
                    continue;
                }
                return new LinkHit(c.getPageFrom(), null, c.getChunkId(), null, "CHUNK",
                        qualityForPage(recognition, c.getPageFrom()), null, c.getText(), null,
                        "APPROXIMATE", null, null);
            }
        }

        if (recognition.getPages() != null) {
            for (RecognizedPage p : recognition.getPages()) {
                if (p == null || !containsAny(p.getMergedText(), probes)) {
                    continue;
                }
                return new LinkHit(p.getPageNo(), null, null, null, "PAGE",
                        StringUtils.hasText(p.getNativeQuality()) ? p.getNativeQuality() : "UNKNOWN",
                        null, p.getMergedText(), null, "PAGE_ONLY", p.getOcrEngine(), p.getOcrModelVersion());
            }
        }
        return null;
    }

    static List<String> buildProbes(String snippetText) {
        Set<String> out = new LinkedHashSet<>();
        if (!StringUtils.hasText(snippetText)) {
            return List.of();
        }
        String needle = compact(snippetText);
        if (needle.length() >= 4) {
            out.add(needle.length() > 24 ? needle.substring(0, 24) : needle);
        }
        Matcher am = AMOUNT_TOKEN.matcher(snippetText);
        while (am.find()) {
            String t = compact(am.group());
            if (t.length() >= 4) {
                out.add(t);
            }
        }
        Matcher dm = DATE_TOKEN.matcher(snippetText);
        while (dm.find()) {
            String t = compact(dm.group());
            if (t.length() >= 4) {
                out.add(t);
            }
        }
        return new ArrayList<>(out);
    }

    private static boolean containsAny(String haystack, List<String> probes) {
        if (!StringUtils.hasText(haystack) || probes == null || probes.isEmpty()) {
            return false;
        }
        String h = compact(haystack);
        for (String p : probes) {
            if (StringUtils.hasText(p) && h.contains(p)) {
                return true;
            }
        }
        return false;
    }

    private static String qualityForPage(RecognitionResult recognition, int pageNo) {
        if (recognition.getPages() == null) {
            return "UNKNOWN";
        }
        for (RecognizedPage p : recognition.getPages()) {
            if (p != null && p.getPageNo() == pageNo && StringUtils.hasText(p.getNativeQuality())) {
                return p.getNativeQuality();
            }
        }
        return "UNKNOWN";
    }

    private static String compact(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase();
    }

    private static BoundingBox toBox(PageElement e) {
        if (e.getBboxX() == null || e.getBboxY() == null || e.getBboxW() == null || e.getBboxH() == null) return null;
        return BoundingBox.builder().x(e.getBboxX()).y(e.getBboxY()).width(e.getBboxW()).height(e.getBboxH()).build();
    }

    private record LinkHit(Integer pageNo, String elementId, String chunkId, String blockId,
            String evidenceType, String recognitionQuality, BoundingBox bbox, String rawText, String textHash,
            String locationType, String engine, String modelVersion) {}
}
