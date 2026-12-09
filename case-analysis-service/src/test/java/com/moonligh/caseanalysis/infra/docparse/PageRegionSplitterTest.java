package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PageRegionSplitterTest {

    @Test
    void splitsStackedBlocksAcrossHorizontalGap() throws Exception {
        byte[] png = stackedTwoBlocksPng();
        List<PageRegion> regions = PageRegionSplitter.split(png, 4);
        assertTrue(regions.size() >= 2, "expected >=2 regions, got " + regions.size());
        // top region above bottom
        assertTrue(regions.get(0).getBboxY() < regions.get(1).getBboxY());
        // relative coords in 0..1
        for (PageRegion r : regions) {
            assertTrue(r.getBboxW() > 0 && r.getBboxH() > 0);
            assertTrue(r.getBboxY() + r.getBboxH() <= 1.01);
        }
    }

    @Test
    void blankImageReturnsEmpty() throws Exception {
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        assertTrue(PageRegionSplitter.split(baos.toByteArray(), 4).isEmpty());
    }

    @Test
    void respectsMaxRegions() throws Exception {
        byte[] png = stackedNBlocksPng(5);
        List<PageRegion> regions = PageRegionSplitter.split(png, 3);
        assertTrue(regions.size() <= 3);
        assertFalse(regions.isEmpty());
    }

    private static byte[] stackedTwoBlocksPng() throws Exception {
        return stackedNBlocksPng(2);
    }

    private static byte[] stackedNBlocksPng(int n) throws Exception {
        int w = 240;
        int band = 80;
        int gap = 40;
        int h = n * band + (n - 1) * gap + 20;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        for (int i = 0; i < n; i++) {
            int y = 10 + i * (band + gap);
            g.setColor(i % 2 == 0 ? new Color(40, 40, 40) : new Color(60, 60, 180));
            g.fillRect(20, y, w - 40, band);
        }
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
