package com.moonligh.caseanalysis.infra.docparse;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.springframework.util.StringUtils;

/**
 * 表格页朝向校正：竖版画布上的横表扫描先转 90° 成横版，再送 OCR。
 * <p>已是横版（宽≥高）则不旋转，交给引擎侧方向分类即可。
 */
public final class PageImageOrientation {

    public record Result(byte[] png, boolean rotated, int degreesClockwise) {
        public static Result unchanged(byte[] png) {
            return new Result(png == null ? new byte[0] : png, false, 0);
        }
    }

    private PageImageOrientation() {}

    /**
     * 竖版（高明显大于宽）→ 顺时针 90°；失败则原图返回。
     */
    public static Result correctForTableOcr(byte[] png) {
        if (png == null || png.length == 0) {
            return Result.unchanged(png);
        }
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null) {
                return Result.unchanged(png);
            }
            int w = src.getWidth();
            int h = src.getHeight();
            if (h <= w * 1.05) {
                return Result.unchanged(png);
            }
            BufferedImage rotated = rotateClockwise90(src);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (!ImageIO.write(rotated, "png", bos)) {
                return Result.unchanged(png);
            }
            return new Result(bos.toByteArray(), true, 90);
        } catch (Exception e) {
            return Result.unchanged(png);
        }
    }

    static BufferedImage rotateClockwise90(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dst = new BufferedImage(h, w, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.translate(h, 0);
        g.rotate(Math.PI / 2);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return dst;
    }

    public static boolean looksLikeTableStrategy(String strategyName) {
        return StringUtils.hasText(strategyName) && "TABLE".equalsIgnoreCase(strategyName.trim());
    }
}
