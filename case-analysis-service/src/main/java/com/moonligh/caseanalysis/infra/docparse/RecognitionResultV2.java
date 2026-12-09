package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import lombok.Builder;
import lombok.Value;

/** 对外的版本化识别契约；旧 API 通过适配器继续可用。 */
@Value @Builder
public class RecognitionResultV2 {
    String schemaVersion;
    String pipelineVersion;
    MaterialIdentity material;
    RecognitionSummary summary;
    List<RecognizedPage> pages;
    List<OcrTextBlock> blocks;
    List<PageElement> elements;
    List<MaterialChunk> chunks;
    List<LegalFieldCandidate> legalFields;
    List<OcrConflict> conflicts;
    String continuousText;
    String digest;
    RecognitionProvenance provenance;
    RecognitionDiagnostics diagnostics;

    @Value @Builder public static class MaterialIdentity { String attachmentId; String fileName; String contentHash; String sourceFormat; }
    @Value @Builder public static class RecognitionSummary { RecognizeJobStatus status; int pageTotal; int pageSuccess; List<Integer> unreadablePages; int reviewRequired; }
    @Value @Builder public static class RecognitionProvenance { String primaryEngine; String primaryModel; String promptVersion; String fingerprint; }
    @Value @Builder public static class RecognitionDiagnostics { int conflictCount; int exactBlockCount; int preprocessedPageCount; List<String> warnings; }
}
