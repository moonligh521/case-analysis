package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.springframework.util.StringUtils;

/**
 * 页版面启发式分析（渲染后、正式 OCR 前）。通用规则，无案由特判。
 */
public final class PageLayoutAnalyzer {

    public record Guess(PageLayoutKind kind, double confidence) {}

    private PageLayoutAnalyzer() {}

    public static Guess analyze(byte[] pngBytes, String nativeTextHint) {
        Guess fromText = guessFromText(nativeTextHint);
        Guess fromImage = guessFromImage(pngBytes);
        Guess base;
        if (fromText.confidence() >= 0.7) {
            base = fromText;
        } else if (fromImage.confidence() >= fromText.confidence()) {
            base = fromImage;
        } else {
            base = fromText.kind() != PageLayoutKind.UNKNOWN ? fromText : fromImage;
        }
        Guess mixed = guessMixedFromSplit(pngBytes);
        if (mixed.kind() == PageLayoutKind.MIXED && mixed.confidence() >= base.confidence()) {
            base = mixed;
        }
        return demoteSpuriousChat(base, nativeTextHint, fromText);
    }

    /**
     * 图像聊天气泡易误伤合同扫描页；有正文/表单文本旁证或无时间戳时降级。
     */
    static Guess demoteSpuriousChat(Guess result, String nativeText, Guess fromText) {
        if (result == null || result.kind() != PageLayoutKind.CHAT_SCREENSHOT) {
            return result;
        }
        if (fromText != null
                && (fromText.kind() == PageLayoutKind.PLAIN_TEXT
                        || fromText.kind() == PageLayoutKind.TABLE
                        || fromText.kind() == PageLayoutKind.FORM_RECEIPT)
                && fromText.confidence() >= 0.4) {
            return fromText;
        }
        if (looksLikeContractBody(nativeText)) {
            return new Guess(PageLayoutKind.PLAIN_TEXT, 0.55);
        }
        if (looksLikeTableHeaders(nativeText)) {
            return new Guess(PageLayoutKind.TABLE, 0.7);
        }
        // 无时间戳旁证的「纯图像 CHAT」不可信 → 未知走 DEFAULT，避免 [时间不明] 污染
        if (!hasChatTimeSignals(nativeText)) {
            return new Guess(PageLayoutKind.UNKNOWN, 0.35);
        }
        return result;
    }

    static boolean looksLikeContractBody(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String t = text;
        int hits = 0;
        if (t.contains("甲方") || t.contains("乙方")) {
            hits++;
        }
        if (t.contains("合同") || t.contains("价款") || t.contains("违约")) {
            hits++;
        }
        if (t.matches("(?s).*第[一二三四五六七八九十百零0-9]+条.*")) {
            hits += 2;
        }
        return hits >= 2;
    }

    static boolean looksLikeTableHeaders(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String t = text;
        int hits = 0;
        // 表头结构词（非案由词表）：清单行列常见列名
        if (t.contains("序号")) {
            hits++;
        }
        if (t.contains("单价") || t.contains("合计") || t.contains("金额")) {
            hits++;
        }
        if (t.contains("数量") || t.contains("单位")) {
            hits++;
        }
        if (t.contains("产品名称") || t.contains("品牌") || t.contains("型号") || t.contains("参数")) {
            hits++;
        }
        if (t.contains("清单") && (t.contains("报价") || t.contains("设备"))) {
            hits++;
        }
        return hits >= 2;
    }

    static boolean looksLikeInventoryPage(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        // 必须有「序号」列信号，避免「第一条…设备清单及报价文件」条款句误判
        if (!(text.contains("序号") || text.contains("产品名称") && text.contains("单价"))) {
            return false;
        }
        return looksLikeTableHeaders(text)
                || (text.contains("单价") && (text.contains("合计") || text.contains("数量")))
                || (text.contains("清单") && text.contains("报价") && text.contains("序号"));
    }

    /**
     * 合同条款正文（有「第×条」且无清单表头）——禁止强制 TABLE。
     */
    static boolean looksLikeClausePage(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        if (looksLikeInventoryPage(text)) {
            return false;
        }
        return looksLikeContractBody(text)
                || text.matches("(?s).*第[一二三四五六七八九十百零0-9]+条.*");
    }

    static boolean hasChatTimeSignals(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        int timeHits = 0;
        for (String line : text.split("\\R")) {
            String s = line.trim();
            if (s.matches(".*\\b\\d{1,2}:\\d{2}\\b.*") || s.matches(".*\\d{1,2}：\\d{2}.*")) {
                timeHits++;
            }
        }
        return timeHits >= 2;
    }

    /** 水平投影切出 ≥2 区且区间成分不同 → MIXED */
    static Guess guessMixedFromSplit(byte[] pngBytes) {
        List<PageRegion> regions = PageRegionSplitter.split(pngBytes, 4);
        if (regions.size() < 2) {
            return new Guess(PageLayoutKind.UNKNOWN, 0.0);
        }
        long distinct = regions.stream().map(PageRegion::getKind).distinct().count();
        if (distinct >= 2) {
            return new Guess(PageLayoutKind.MIXED, 0.8);
        }
        // 同成分但明显分段（大空白）也标 MIXED，便于分区 OCR
        if (regions.size() >= 2) {
            return new Guess(PageLayoutKind.MIXED, 0.65);
        }
        return new Guess(PageLayoutKind.UNKNOWN, 0.0);
    }

    /**
     * 文本侧版面猜测：结构信号优先；表头列名仅作弱增强（非案由绑定）。
     */
    static Guess guessFromText(String nativeText) {
        if (!StringUtils.hasText(nativeText)) {
            return new Guess(PageLayoutKind.UNKNOWN, 0.2);
        }
        String t = nativeText;
        int scoreTable = 0;
        int scoreForm = 0;
        int scoreChat = 0;

        if (looksLikeTableHeaders(t)) {
            scoreTable += 3;
        }

        // Markdown / 管道表
        if (t.contains("|---") || t.contains("| ---")) {
            scoreTable += 3;
        }
        int pipeLines = 0;
        int tabLines = 0;
        int kvLines = 0;
        int timeHits = 0;
        int shortLines = 0;
        int indexedRows = 0;
        String[] lines = t.split("\\R");
        for (String line : lines) {
            String s = line.trim();
            if (s.isEmpty()) {
                continue;
            }
            if (s.length() <= 28) {
                shortLines++;
            }
            if (s.indexOf('|') >= 0 && countChar(s, '|') >= 2) {
                pipeLines++;
            }
            if (s.indexOf('\t') >= 0 && countChar(s, '\t') >= 2) {
                tabLines++;
            }
            if (s.matches("^\\d{1,3}[.、．)\\s].{4,}")) {
                indexedRows++;
            }
            // 字段名较短 + 冒号 + 值：单据/表单结构，语种无关
            if (s.matches("^.{1,16}[:：]\\s*.{1,80}$") && !s.matches(".*\\d{1,2}:\\d{2}.*")) {
                kvLines++;
            }
            if (s.matches(".*\\b\\d{1,2}:\\d{2}\\b.*") || s.matches(".*\\d{1,2}：\\d{2}.*")) {
                timeHits++;
            }
        }
        if (pipeLines >= 2 || tabLines >= 2) {
            scoreTable += 3;
        } else if (pipeLines == 1 || tabLines == 1) {
            scoreTable += 1;
        }
        if (indexedRows >= 3 && (t.contains("¥") || t.contains("￥") || t.contains("合计"))) {
            scoreTable += 2;
        }
        if (kvLines >= 3) {
            scoreForm += 3;
        } else if (kvLines == 2) {
            scoreForm += 1;
        }
        // 多条时间戳 + 短行密度 → 聊天/消息流（不依赖 App 名）
        if (timeHits >= 2 && shortLines >= 3) {
            scoreChat += 3;
        } else if (timeHits >= 2) {
            scoreChat += 2;
        }
        // 合同条款正文压过弱聊天分
        if (looksLikeContractBody(t)) {
            scoreChat = 0;
        }

        if (scoreTable >= 3) {
            return new Guess(PageLayoutKind.TABLE, 0.75);
        }
        if (scoreForm >= 3) {
            return new Guess(PageLayoutKind.FORM_RECEIPT, 0.7);
        }
        if (scoreChat >= 3) {
            return new Guess(PageLayoutKind.CHAT_SCREENSHOT, 0.65);
        }
        if (OcrContentNormalizer.countEffective(t) >= 40) {
            return new Guess(PageLayoutKind.PLAIN_TEXT, 0.5);
        }
        return new Guess(PageLayoutKind.UNKNOWN, 0.3);
    }

    private static int countChar(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }

    static Guess guessFromImage(byte[] pngBytes) {
        if (pngBytes == null || pngBytes.length == 0) {
            return new Guess(PageLayoutKind.UNKNOWN, 0.1);
        }
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(pngBytes));
            if (src == null) {
                return new Guess(PageLayoutKind.UNKNOWN, 0.1);
            }
            BufferedImage img = downsample(src, 480);
            double hLine = horizontalLineDensity(img);
            double edge = edgeDensity(img);
            double colorVar = colorBlockiness(img);
            double rowReg = textRowRegularity(img);
            // 仅「可见表线」才从图像判 TABLE。无表线的多列/行带在合同正文也常见，
            // 一律不当表格，走 PLAIN/DEFAULT，避免任意扫描合同被误用 TABLE 策略。
            if (hLine >= 0.05 && edge >= 0.10) {
                return new Guess(PageLayoutKind.TABLE, Math.min(0.85, 0.55 + hLine));
            }
            // 聊天气泡：提高门槛，且排斥规律行带（更像正文/表）
            if (colorVar >= 0.22 && edge < 0.15 && rowReg < 0.40) {
                return new Guess(PageLayoutKind.CHAT_SCREENSHOT, 0.6);
            }
            if (edge < 0.06) {
                return new Guess(PageLayoutKind.PHOTO_STAMP, 0.5);
            }
            if (edge >= 0.1) {
                return new Guess(PageLayoutKind.PLAIN_TEXT, 0.45);
            }
            return new Guess(PageLayoutKind.UNKNOWN, 0.35);
        } catch (Exception e) {
            return new Guess(PageLayoutKind.UNKNOWN, 0.1);
        }
    }

    public static OcrPromptStrategy toPromptStrategy(PageLayoutKind kind) {
        if (kind == null) {
            return OcrPromptStrategy.DEFAULT;
        }
        return switch (kind) {
            case TABLE -> OcrPromptStrategy.TABLE;
            case CHAT_SCREENSHOT -> OcrPromptStrategy.CHAT;
            case FORM_RECEIPT -> OcrPromptStrategy.FORM;
            case PHOTO_STAMP -> OcrPromptStrategy.PHOTO;
            case MIXED -> OcrPromptStrategy.MIXED;
            default -> OcrPromptStrategy.DEFAULT;
        };
    }

    /** 区域/整页策略：无聊天时间戳旁证时禁止 CHAT；有条款正文信号时禁止 TABLE。 */
    public static OcrPromptStrategy toPromptStrategySafe(PageLayoutKind kind, String textHint) {
        OcrPromptStrategy st = toPromptStrategy(kind);
        if (st == OcrPromptStrategy.CHAT && !hasChatTimeSignals(textHint)) {
            return OcrPromptStrategy.DEFAULT;
        }
        // 空文本不降 TABLE（可能是有表线的扫描表）；仅当文本明确是条款时降
        if (st == OcrPromptStrategy.TABLE
                && StringUtils.hasText(textHint)
                && looksLikeClausePage(textHint)
                && !looksLikeInventoryPage(textHint)) {
            return OcrPromptStrategy.DEFAULT;
        }
        return st;
    }

    private static BufferedImage downsample(BufferedImage src, int maxSide) {
        int w = src.getWidth();
        int h = src.getHeight();
        double scale = Math.min(1.0, (double) maxSide / Math.max(w, h));
        if (scale >= 0.99) {
            return src;
        }
        int nw = Math.max(1, (int) (w * scale));
        int nh = Math.max(1, (int) (h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    /** 水平长暗线占比（表格横线） */
    private static double horizontalLineDensity(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int lineRows = 0;
        for (int y = 0; y < h; y += 2) {
            int darkRun = 0;
            int maxRun = 0;
            for (int x = 0; x < w; x++) {
                int rgb = img.getRGB(x, y);
                int gray = ((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff);
                if (gray < 300) {
                    darkRun++;
                    maxRun = Math.max(maxRun, darkRun);
                } else {
                    darkRun = 0;
                }
            }
            if (maxRun >= w * 0.45) {
                lineRows++;
            }
        }
        return (double) lineRows / Math.max(1, h / 2);
    }

    /**
     * 文字行带规律：水平投影峰数量多且间距相对稳定 → 清单/表格式正文。
     * @return 0~1
     */
    static double textRowRegularity(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (h < 20 || w < 20) {
            return 0;
        }
        double[] ink = new double[h];
        for (int y = 0; y < h; y++) {
            int dark = 0;
            for (int x = 0; x < w; x += 2) {
                if (gray(img.getRGB(x, y)) < 140) {
                    dark++;
                }
            }
            ink[y] = dark;
        }
        double max = 0;
        for (double v : ink) {
            max = Math.max(max, v);
        }
        if (max < 3) {
            return 0;
        }
        double thr = max * 0.28;
        int peaks = 0;
        int lastPeak = -100;
        int gapSum = 0;
        int gapN = 0;
        boolean inPeak = false;
        for (int y = 0; y < h; y++) {
            if (ink[y] >= thr) {
                if (!inPeak && y - lastPeak >= 3) {
                    if (lastPeak >= 0) {
                        gapSum += y - lastPeak;
                        gapN++;
                    }
                    peaks++;
                    lastPeak = y;
                    inPeak = true;
                }
            } else {
                inPeak = false;
            }
        }
        if (peaks < 6) {
            return Math.min(0.45, peaks / 12.0);
        }
        double meanGap = gapN == 0 ? 0 : (double) gapSum / gapN;
        if (meanGap < 4) {
            return 0.35;
        }
        // 间距变异系数低 → 更像表格行
        double var = 0;
        lastPeak = -100;
        inPeak = false;
        int prev = -1;
        for (int y = 0; y < h; y++) {
            if (ink[y] >= thr) {
                if (!inPeak && y - lastPeak >= 3) {
                    if (prev >= 0) {
                        double d = y - prev - meanGap;
                        var += d * d;
                    }
                    prev = y;
                    lastPeak = y;
                    inPeak = true;
                }
            } else {
                inPeak = false;
            }
        }
        double std = gapN <= 1 ? meanGap : Math.sqrt(var / Math.max(1, gapN - 1));
        double cv = meanGap <= 0 ? 1 : std / meanGap;
        double peakScore = Math.min(1.0, peaks / 18.0);
        double stable = cv < 0.55 ? 1.0 : Math.max(0, 1.0 - (cv - 0.55));
        return Math.min(1.0, 0.45 * peakScore + 0.55 * stable);
    }

    /** 垂直空白槽（列分隔）得分 0~1 */
    static double columnGutterScore(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (w < 40) {
            return 0;
        }
        double[] colInk = new double[w];
        for (int x = 0; x < w; x++) {
            int dark = 0;
            for (int y = 0; y < h; y += 2) {
                if (gray(img.getRGB(x, y)) < 140) {
                    dark++;
                }
            }
            colInk[x] = dark;
        }
        double max = 0;
        for (double v : colInk) {
            max = Math.max(max, v);
        }
        if (max < 3) {
            return 0;
        }
        double thr = max * 0.18;
        int gutters = 0;
        int run = 0;
        for (int x = 0; x < w; x++) {
            if (colInk[x] < thr) {
                run++;
            } else {
                if (run >= Math.max(3, w / 40)) {
                    gutters++;
                }
                run = 0;
            }
        }
        if (run >= Math.max(3, w / 40)) {
            gutters++;
        }
        // 2~6 个列槽较像多列表
        if (gutters >= 2 && gutters <= 8) {
            return Math.min(1.0, 0.35 + gutters * 0.1);
        }
        return gutters >= 1 ? 0.25 : 0.0;
    }

    private static double edgeDensity(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int edges = 0;
        int total = 0;
        for (int y = 1; y < h - 1; y += 2) {
            for (int x = 1; x < w - 1; x += 2) {
                int g = gray(img.getRGB(x, y));
                int gx = Math.abs(g - gray(img.getRGB(x + 1, y)));
                int gy = Math.abs(g - gray(img.getRGB(x, y + 1)));
                if (gx + gy > 40) {
                    edges++;
                }
                total++;
            }
        }
        return total == 0 ? 0 : (double) edges / total;
    }

    /** 粗略：相邻块颜色差大 → 聊天气泡感 */
    private static double colorBlockiness(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int block = 16;
        int diffs = 0;
        int comps = 0;
        Integer prev = null;
        for (int y = 0; y < h; y += block) {
            for (int x = 0; x < w; x += block) {
                long sum = 0;
                int n = 0;
                for (int yy = y; yy < Math.min(h, y + block); yy += 2) {
                    for (int xx = x; xx < Math.min(w, x + block); xx += 2) {
                        sum += gray(img.getRGB(xx, yy));
                        n++;
                    }
                }
                int avg = n == 0 ? 0 : (int) (sum / n);
                if (prev != null) {
                    if (Math.abs(avg - prev) > 25) {
                        diffs++;
                    }
                    comps++;
                }
                prev = avg;
            }
        }
        return comps == 0 ? 0 : (double) diffs / comps;
    }

    private static int gray(int rgb) {
        return (((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff)) / 3;
    }
}
