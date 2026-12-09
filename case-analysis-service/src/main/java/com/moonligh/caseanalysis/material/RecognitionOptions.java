package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.common.ocr.OcrArtifact;

/** P01 识别选项。生产路径传入已组装的 {@code precomputed} 工件，避免在 material 内调厂商。 */
public record RecognitionOptions(boolean forceRecognize, OcrArtifact precomputed) {

    public static RecognitionOptions cached(OcrArtifact artifact) {
        return new RecognitionOptions(false, artifact);
    }

    public static RecognitionOptions forced(OcrArtifact artifact) {
        return new RecognitionOptions(true, artifact);
    }
}
