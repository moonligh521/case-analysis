package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;

public final class RecognitionResultV2Adapter {
    private RecognitionResultV2Adapter() {}
    public static RecognitionResultV2 fromLegacy(String attachmentId,RecognitionResult r,OcrProperties props){
        if(r==null)return null;List<RecognizedPage> pages=r.getPages()==null?List.of():r.getPages();
        int review=r.getLegalFields()==null?0:(int)r.getLegalFields().stream().filter(LegalFieldCandidate::isRequiresReview).count();
        String engine=pages.stream().map(RecognizedPage::getOcrEngine).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        String model=pages.stream().map(RecognizedPage::getOcrModel).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        int exact=r.getBlocks()==null?0:(int)r.getBlocks().stream().filter(b->b.getBbox()!=null).count();
        int processed=(int)pages.stream().filter(p->p.getPreprocessingTransforms()!=null&&!p.getPreprocessingTransforms().isEmpty()).count();
        return RecognitionResultV2.builder().schemaVersion("2.0").pipelineVersion(r.getPipelineVersion())
                .material(RecognitionResultV2.MaterialIdentity.builder().attachmentId(attachmentId).fileName(r.getFileName())
                        .contentHash(r.getContentHash()).sourceFormat(r.getSourceFormat()).build())
                .summary(RecognitionResultV2.RecognitionSummary.builder().status(r.getStatus()).pageTotal(r.getPageTotal())
                        .pageSuccess(r.getPageSuccess()).unreadablePages(r.getUnreadablePages()).reviewRequired(review).build())
                .pages(pages).blocks(r.getBlocks()).elements(r.getElements()).chunks(r.getChunks()).legalFields(r.getLegalFields())
                .conflicts(r.getConflicts()).continuousText(r.getContinuousText()).digest(r.getDigest())
                .provenance(RecognitionResultV2.RecognitionProvenance.builder().primaryEngine(engine).primaryModel(model)
                        .promptVersion(props==null?null:props.getRecognizePromptVersion())
                        .fingerprint(props==null?null:RecognitionFingerprint.describe(props)).build())
                .diagnostics(RecognitionResultV2.RecognitionDiagnostics.builder()
                        .conflictCount(r.getConflicts()==null?0:r.getConflicts().size()).exactBlockCount(exact)
                        .preprocessedPageCount(processed).warnings(r.getWarnings()).build()).build();
    }
}
