package com.moonligh.caseanalysis.infra.docparse;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;

/** 垂直条带裁剪（定点补刀用）。 */
public final class BandCropUtil {

    private BandCropUtil() {}

    /**
     * @param y0Frac 上边界比例 [0,1)
     * @param y1Frac 下边界比例 (0,1]
     */
    public static byte[] cropVertical(byte[] png, double y0Frac, double y1Frac) {
        if (png == null || png.length == 0) {
            return null;
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null) {
                return null;
            }
            int h = img.getHeight();
            int w = img.getWidth();
            if (h < 8 || w < 8) {
                return null;
            }
            double a = Math.max(0, Math.min(1, y0Frac));
            double b = Math.max(0, Math.min(1, y1Frac));
            if (b <= a) {
                return null;
            }
            int y0 = Math.max(0, (int) Math.floor(h * a));
            int y1 = Math.min(h, (int) Math.ceil(h * b));
            if (y1 - y0 < 8) {
                return null;
            }
            BufferedImage crop = img.getSubimage(0, y0, w, y1 - y0);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(crop, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }
}
