package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PageImageOrientationTest {

    @Test
    void rotatesPortraitTablePageToLandscape() throws Exception {
        // 竖版画布上的「横表」扫描：先转成横版再 OCR
        byte[] portrait = solidPng(400, 800, Color.WHITE);
        PageImageOrientation.Result r = PageImageOrientation.correctForTableOcr(portrait);
        assertTrue(r.rotated());
        assertEquals(90, r.degreesClockwise());
        BufferedImage out = ImageIO.read(new java.io.ByteArrayInputStream(r.png()));
        assertTrue(out.getWidth() > out.getHeight());
    }

    @Test
    void leavesLandscapeTablePageUnchanged() throws Exception {
        byte[] landscape = solidPng(800, 400, Color.WHITE);
        PageImageOrientation.Result r = PageImageOrientation.correctForTableOcr(landscape);
        assertTrue(!r.rotated());
        assertEquals(0, r.degreesClockwise());
    }

    private static byte[] solidPng(int w, int h, Color c) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(c);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }
}
