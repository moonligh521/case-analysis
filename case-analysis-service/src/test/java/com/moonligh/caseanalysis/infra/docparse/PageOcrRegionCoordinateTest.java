package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PageOcrRegionCoordinateTest {
    @Test void mapsCropCoordinatesBackToOriginalPage() throws Exception {
        BufferedImage page=new BufferedImage(1000,2000,BufferedImage.TYPE_INT_RGB);ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(page,"png",out);
        PageRegion region=PageRegion.builder().regionId("r1").bboxX(.1).bboxY(.2).bboxW(.5).bboxH(.25).build();
        BoundingBox cropBox=BoundingBox.builder().x(100).y(100).width(200).height(100).pageWidth(500).pageHeight(500).build();
        OcrTextBlock block=OcrTextBlock.builder().rawText("金额100元").bbox(cropBox).build();
        BoundingBox mapped=PageOcrExecutor.toPageBlocks(List.of(block),region,out.toByteArray(),3).get(0).getBbox();
        assertEquals(200,mapped.getX());assertEquals(500,mapped.getY());assertEquals(200,mapped.getWidth());assertEquals(100,mapped.getHeight());
    }
}
