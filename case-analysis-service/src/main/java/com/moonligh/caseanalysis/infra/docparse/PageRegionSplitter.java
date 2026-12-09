package com.moonligh.caseanalysis.infra.docparse;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * 水平投影空白带切块（通用，无案由特判）。最多 {@code maxRegions} 区。
 */
public final class PageRegionSplitter {

    private PageRegionSplitter() {}

    public static List<PageRegion> split(byte[] pngBytes, int maxRegions) {
        if (pngBytes == null || pngBytes.length == 0 || maxRegions < 2) {
            return List.of();
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
            if (img == null) {
                return List.of();
            }
            int w = img.getWidth();
            int h = img.getHeight();
            if (w < 16 || h < 32) {
                return List.of();
            }
            double[] ink = rowInkRatio(img);
            List<int[]> bands = contentBands(ink, h);
            if (bands.size() < 2) {
                return List.of();
            }
            // 合并过多带：保留最大 gap 分割成 <= maxRegions
            bands = reduceBands(bands, ink, maxRegions);
            if (bands.size() < 2) {
                return List.of();
            }
            return bandsToRegions(img, w, h, bands);
        } catch (Exception e) {
            return List.of();
        }
    }

    /** VL 预检给出的相对 bbox 切块 */
    public static List<PageRegion> splitFromBoxes(
            byte[] pngBytes, List<PageLayoutVlAnalyzer.RegionBox> boxes, int maxRegions) {
        if (pngBytes == null || boxes == null || boxes.size() < 2) {
            return List.of();
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
            if (img == null) {
                return List.of();
            }
            int w = img.getWidth();
            int h = img.getHeight();
            List<PageRegion> out = new ArrayList<>();
            int limit = Math.min(maxRegions, boxes.size());
            for (int i = 0; i < limit; i++) {
                PageLayoutVlAnalyzer.RegionBox b = boxes.get(i);
                int x0 = Math.max(0, (int) Math.floor(b.x() * w));
                int y0 = Math.max(0, (int) Math.floor(b.y() * h));
                int rw = Math.min(w - x0, Math.max(1, (int) Math.ceil(b.w() * w)));
                int rh = Math.min(h - y0, Math.max(1, (int) Math.ceil(b.h() * h)));
                if (rw < 8 || rh < 8) {
                    continue;
                }
                BufferedImage crop = img.getSubimage(x0, y0, rw, rh);
                byte[] cropPng = toPng(crop);
                PageLayoutKind kind = b.kind() == null || b.kind() == PageLayoutKind.MIXED || b.kind() == PageLayoutKind.UNKNOWN
                        ? PageLayoutAnalyzer.guessFromImage(cropPng).kind()
                        : b.kind();
                if (kind == PageLayoutKind.MIXED || kind == PageLayoutKind.UNKNOWN) {
                    kind = PageLayoutKind.PLAIN_TEXT;
                }
                out.add(PageRegion.builder()
                        .regionId("vl" + (i + 1))
                        .pageNo(0)
                        .kind(kind)
                        .bboxX(b.x())
                        .bboxY(b.y())
                        .bboxW(b.w())
                        .bboxH(b.h())
                        .confidence(0.75)
                        .status(PageRecognizeStatus.SUCCESS)
                        .cropPng(cropPng)
                        .build());
            }
            return out.size() >= 2 ? out : List.of();
        } catch (Exception e) {
            return List.of();
        }
    }

    private static List<PageRegion> bandsToRegions(BufferedImage img, int w, int h, List<int[]> bands)
            throws Exception {
            List<PageRegion> out = new ArrayList<>(bands.size());
            for (int i = 0; i < bands.size(); i++) {
                int[] b = bands.get(i);
                int y0 = Math.max(0, b[0]);
                int y1 = Math.min(h, b[1]);
                if (y1 - y0 < 8) {
                    continue;
                }
                BufferedImage crop = img.getSubimage(0, y0, w, y1 - y0);
                byte[] cropPng = toPng(crop);
                PageLayoutAnalyzer.Guess guess = PageLayoutAnalyzer.guessFromImage(cropPng);
                out.add(PageRegion.builder()
                        .regionId("r" + (i + 1))
                        .pageNo(0)
                        .kind(guess.kind() == PageLayoutKind.MIXED || guess.kind() == PageLayoutKind.UNKNOWN
                                ? PageLayoutKind.PLAIN_TEXT
                                : guess.kind())
                        .bboxX(0)
                        .bboxY((double) y0 / h)
                        .bboxW(1.0)
                        .bboxH((double) (y1 - y0) / h)
                        .confidence(guess.confidence())
                        .status(PageRecognizeStatus.SUCCESS)
                        .cropPng(cropPng)
                        .build());
            }
            return out.size() >= 2 ? out : List.of();
    }

    /** 每行暗像素占比 */
    static double[] rowInkRatio(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        double[] ink = new double[h];
        for (int y = 0; y < h; y++) {
            int dark = 0;
            for (int x = 0; x < w; x += 2) {
                int rgb = img.getRGB(x, y);
                int gray = (((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff)) / 3;
                if (gray < 210) {
                    dark++;
                }
            }
            ink[y] = (double) dark / Math.max(1, w / 2);
        }
        return ink;
    }

    /** 连续有墨区 [yStart, yEndExclusive) */
    static List<int[]> contentBands(double[] ink, int h) {
        double thr = 0.04;
        List<int[]> bands = new ArrayList<>();
        int start = -1;
        for (int y = 0; y < h; y++) {
            boolean content = ink[y] >= thr;
            if (content && start < 0) {
                start = y;
            } else if (!content && start >= 0) {
                if (y - start >= 12) {
                    bands.add(new int[] {start, y});
                }
                start = -1;
            }
        }
        if (start >= 0 && h - start >= 12) {
            bands.add(new int[] {start, h});
        }
        // 间隔过小则合并（同一内容块内细缝）
        return mergeCloseBands(bands, Math.max(8, h / 40));
    }

    static List<int[]> mergeCloseBands(List<int[]> bands, int minGap) {
        if (bands.isEmpty()) {
            return bands;
        }
        List<int[]> out = new ArrayList<>();
        int[] cur = bands.get(0).clone();
        for (int i = 1; i < bands.size(); i++) {
            int[] n = bands.get(i);
            if (n[0] - cur[1] < minGap) {
                cur[1] = n[1];
            } else {
                out.add(cur);
                cur = n.clone();
            }
        }
        out.add(cur);
        return out;
    }

    /** 若带数过多：在最大空白处反复合并两侧，直到 <= max */
    static List<int[]> reduceBands(List<int[]> bands, double[] ink, int max) {
        List<int[]> cur = new ArrayList<>(bands);
        while (cur.size() > max) {
            int mergeAt = -1;
            int smallestGap = Integer.MAX_VALUE;
            for (int i = 0; i < cur.size() - 1; i++) {
                int gap = cur.get(i + 1)[0] - cur.get(i)[1];
                if (gap < smallestGap) {
                    smallestGap = gap;
                    mergeAt = i;
                }
            }
            if (mergeAt < 0) {
                break;
            }
            int[] a = cur.get(mergeAt);
            int[] b = cur.get(mergeAt + 1);
            cur.set(mergeAt, new int[] {a[0], b[1]});
            cur.remove(mergeAt + 1);
        }
        // 丢弃过短带
        cur.removeIf(b -> b[1] - b[0] < 16);
        return cur;
    }

    static byte[] toPng(BufferedImage img) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
