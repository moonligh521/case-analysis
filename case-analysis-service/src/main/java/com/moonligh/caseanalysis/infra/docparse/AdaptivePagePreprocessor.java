package com.moonligh.caseanalysis.infra.docparse;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.RescaleOp;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** 可审计的轻量自适应预处理；清晰页不处理，不覆盖原图。 */
public class AdaptivePagePreprocessor implements PagePreprocessor {

    @Override
    public PreprocessResult process(int pageNo, byte[] original, PageQualityProfile before) {
        if (original == null || original.length == 0 || before == null || before.isLikelyBlank()) {
            return result(original, original, before, before, List.of());
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(original));
            if (image == null) return result(original, original, before, before, List.of());
            List<AppliedTransform> transforms = new ArrayList<>();
            BufferedImage processed = image;
            if (before.getContrastScore() != null && before.getContrastScore() < 0.23) {
                RescaleOp op = new RescaleOp(1.25f, -18f, null);
                processed = op.filter(processed, null);
                transforms.add(AppliedTransform.builder().code("CONTRAST_STRETCH")
                        .parameters(Map.of("scale", 1.25, "offset", -18))
                        .reason("LOW_CONTRAST").build());
            }
            if (before.getBlurScore() != null && before.getBlurScore() < 80
                    && Math.min(processed.getWidth(), processed.getHeight()) < 1600) {
                int w = processed.getWidth() * 2, h = processed.getHeight() * 2;
                BufferedImage scaled = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = scaled.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(processed, 0, 0, w, h, null); g.dispose(); processed = scaled;
                transforms.add(AppliedTransform.builder().code("UPSCALE")
                        .parameters(Map.of("factor", 2)).reason("BLUR_OR_SMALL_TEXT").build());
            }
            if (transforms.isEmpty()) return result(original, original, before, before, List.of());
            ByteArrayOutputStream out = new ByteArrayOutputStream(); ImageIO.write(processed, "png", out);
            byte[] bytes = out.toByteArray();
            return result(original, bytes, before, PageQualityAnalyzer.analyze(pageNo, bytes, null), List.copyOf(transforms));
        } catch (Exception ignored) {
            return result(original, original, before, before, List.of());
        }
    }

    private static PreprocessResult result(byte[] original, byte[] processed, PageQualityProfile before,
            PageQualityProfile after, List<AppliedTransform> transforms) {
        return PreprocessResult.builder().originalPng(original).processedPng(processed)
                .before(before).after(after).transforms(transforms).build();
    }
}
