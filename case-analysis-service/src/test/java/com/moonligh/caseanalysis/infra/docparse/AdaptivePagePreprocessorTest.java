package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class AdaptivePagePreprocessorTest {
    @Test
    void keepsOriginalAndRecordsTransform() throws Exception {
        BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream(); ImageIO.write(image, "png", out);
        byte[] original = out.toByteArray();
        PageQualityProfile quality = PageQualityProfile.builder().pageNo(1).contrastScore(.1)
                .blurScore(20d).qualityFlags(java.util.List.of("LOW_CONTRAST", "BLUR")).build();
        PreprocessResult result = new AdaptivePagePreprocessor().process(1, original, quality);
        assertArrayEquals(original, result.getOriginalPng());
        assertTrue(result.getTransforms().stream().anyMatch(t -> "CONTRAST_STRETCH".equals(t.getCode())));
    }
}
