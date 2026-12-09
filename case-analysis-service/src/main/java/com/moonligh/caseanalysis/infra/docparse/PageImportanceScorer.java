package com.moonligh.caseanalysis.infra.docparse;

import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 页重要性评分（0–100）：通用启发式，禁止案由/当事人特判。
 * <p>优先合同/协议条款结构页，压低纯营销/聊天框/小票抢占 digest 预算。
 */
public final class PageImportanceScorer {

    private static final Pattern MONEY =
            Pattern.compile("[￥¥]?\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?\\s*元|金额|大写|[零壹贰叁肆伍陆柒捌玖拾佰仟万亿]+圆");
    private static final Pattern DATE =
            Pattern.compile("\\d{4}\\s*年\\s*\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日|\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}");
    private static final Pattern LONG_ID =
            Pattern.compile("\\d{11,}|[A-Za-z]{2}\\d{10,}|统一社会信用|税号|运单|单号");
    /** 合同/协议版式结构（非当事人词典） */
    private static final Pattern CONTRACT_STRUCTURE = Pattern.compile(
            "合同编号|合作协议|分销协议|特许经营|甲\\s*方|乙\\s*方|鉴于[:：]|第\\s*[一二三四五六七八九十\\d]+\\s*条"
                    + "|本合同|本协议|权利与义务|签章|盖章后|签字或盖章|一式[贰两]份");
    /** 解除/退出/违约等条款信号 */
    private static final Pattern CLAUSE_RIGHTS = Pattern.compile(
            "解除|终止|退出|违约|退还|不予返还|提前\\s*\\d+\\s*天|书面同意|送达|质检|起诉|答辩");
    private static final Pattern DOC_WORDS =
            Pattern.compile("合同|协议|签章|签字|盖章|送达|快递|质检|起诉|答辩|清单|附件|授权");
    private static final Pattern VOUCHER_ONLY =
            Pattern.compile("发票|收据|电子发票|开票日期|收款方|美团|外卖");
    private static final Pattern TABLEISH = Pattern.compile("\\|\\s*---|序号|产品名称|单价|数量");
    private static final Pattern MARKETING =
            Pattern.compile("销量暴涨|名利双收|引流|复购|招商会|科学队长运营|暖场|直播间");
    /** 聊天截图 UI 噪声 */
    private static final Pattern CHAT_UI =
            Pattern.compile("\\d{1,2}:\\d{2}\\s*4G|4G\\+?\\s*\\d{1,3}%|通话时长|微信电脑版");

    private PageImportanceScorer() {}

    public static int score(RecognizedPage page, int pageTotal, int highMinChars) {
        if (page == null || page.getStatus() != PageRecognizeStatus.SUCCESS) {
            return 0;
        }
        String text = OcrContentNormalizer.normalize(page.getMergedText());
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        int score = scoreText(text, highMinChars);
        int pageNo = page.getPageNo();
        if (pageNo == 1 || (pageTotal > 0 && pageNo == pageTotal)) {
            score += 8;
        }
        if (page.getLayoutKind() == PageLayoutKind.CHAT_SCREENSHOT) {
            score -= 12;
        }
        if (page.getLayoutKind() == PageLayoutKind.FORM_RECEIPT
                && !CONTRACT_STRUCTURE.matcher(text).find()) {
            score -= 8;
        }
        if (page.getLayoutKind() == PageLayoutKind.FORM_RECEIPT
                && MONEY.matcher(text).find()
                && DATE.matcher(text).find()) {
            score += 10;
        }
        return Math.max(0, Math.min(100, score));
    }

    /**
     * 纯文本评分（整理分块裁剪用）：同页评分启发式，不含版面/页码加成。
     */
    public static int scoreText(String raw, int highMinChars) {
        String text = OcrContentNormalizer.normalize(raw);
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        int score = 0;
        int eff = OcrContentNormalizer.countEffective(text);
        boolean hasMoney = MONEY.matcher(text).find();
        boolean hasDate = DATE.matcher(text).find();
        boolean contract = CONTRACT_STRUCTURE.matcher(text).find();
        boolean clause = CLAUSE_RIGHTS.matcher(text).find();
        boolean docWord = DOC_WORDS.matcher(text).find();
        boolean voucher = VOUCHER_ONLY.matcher(text).find();
        boolean chatUi = CHAT_UI.matcher(text).find();
        boolean marketing = MARKETING.matcher(text).find();

        if (hasMoney) {
            score += 25;
        }
        if (hasDate) {
            score += 15;
        }
        if (LONG_ID.matcher(text).find()) {
            score += 15;
        }
        if (contract) {
            score += 28;
        } else if (docWord) {
            score += 10;
        }
        if (clause) {
            score += 18;
        }
        if (TABLEISH.matcher(text).find() || text.contains("|")) {
            score += contract ? 10 : 6;
        }
        // 履约关键词（验收/质保/付款）利于大合同整理优先
        if (Pattern.compile("验收|质保|付款|支付|交货|交付|违约|解除").matcher(text).find()) {
            score += 12;
        }
        int minChars = Math.max(8, highMinChars);
        if (eff < minChars * 2) {
            score -= 20;
        }
        if (marketing && !hasMoney && !hasDate) {
            score -= 18;
        }
        if (chatUi && !contract && !clause) {
            score -= 16;
        }
        if (voucher && !contract && !clause) {
            score -= 14;
        }
        return Math.max(0, Math.min(100, score));
    }

    public enum Tier {
        L1,
        L2,
        L3
    }

    public static Tier tier(int score, int highThreshold, int midThreshold) {
        if (score >= highThreshold) {
            return Tier.L1;
        }
        if (score >= midThreshold) {
            return Tier.L2;
        }
        return Tier.L3;
    }

    /** 抽取关键 token（金额/日期/长数字），供合并护栏 */
    public static java.util.LinkedHashSet<String> extractCriticalTokens(String text) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        if (!StringUtils.hasText(text)) {
            return set;
        }
        String n = text;
        var mMoney = Pattern.compile("\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?\\s*元").matcher(n);
        while (mMoney.find()) {
            set.add(mMoney.group().replaceAll("\\s+", ""));
        }
        var mDate = DATE.matcher(n);
        while (mDate.find()) {
            set.add(mDate.group().replaceAll("\\s+", ""));
        }
        var mId = Pattern.compile("\\d{12,}").matcher(n);
        while (mId.find()) {
            String g = mId.group();
            if (g.length() <= 22) {
                set.add(g);
            }
        }
        return set;
    }
}
