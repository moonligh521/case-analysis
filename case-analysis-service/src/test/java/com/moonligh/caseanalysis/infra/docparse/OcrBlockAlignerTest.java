package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import org.junit.jupiter.api.Test;

class OcrBlockAlignerTest {
    @Test void alignsSameRegionEvenWhenAmountDiffers(){
        BoundingBox a=BoundingBox.builder().x(10).y(20).width(200).height(40).pageWidth(1000).pageHeight(1400).build();
        BoundingBox b=BoundingBox.builder().x(12).y(21).width(198).height(42).pageWidth(1000).pageHeight(1400).build();
        var p=OcrTextBlock.builder().blockId("p").rawText("金额130500元").normalizedText("金额130500元").bbox(a).build();
        var s=OcrTextBlock.builder().blockId("s").rawText("金13050元").normalizedText("金13050元").bbox(b).build();
        var matches=OcrBlockAligner.align(List.of(p),List.of(s));assertEquals(1,matches.size());assertTrue(matches.get(0).getBboxIou()>.8);
    }
}
