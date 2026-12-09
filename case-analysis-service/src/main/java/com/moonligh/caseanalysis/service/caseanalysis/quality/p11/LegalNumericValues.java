package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Unit-aware legal result values. Percentages and money deliberately use separate sets. */
record LegalNumericValues(Set<BigDecimal> percentages, Set<BigDecimal> money) {
    private static final String NUMBER = "[+-]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
    private static final Pattern PERCENT = Pattern.compile("(" + NUMBER + ")\\s*[%％]");
    private static final Pattern MONEY = Pattern.compile("(" + NUMBER + ")\\s*(万)?元");
    private static final Pattern PLAIN_NUMBER = Pattern.compile("^\\s*(" + NUMBER + ")\\s*$");

    LegalNumericValues {
        percentages = Set.copyOf(percentages);
        money = Set.copyOf(money);
    }

    static LegalNumericValues from(Object root) {
        LegalNumericValues textValues = fromStrings(StructuredTextWalker.strings(root));
        Set<BigDecimal> money = new LinkedHashSet<>(textValues.money());
        collectStructuredAmounts(root, money);
        return new LegalNumericValues(textValues.percentages(), money);
    }

    static LegalNumericValues fromAssertions(String projection, Object root) {
        return fromStrings(StructuredTextWalker.assertionStrings(projection, root));
    }

    private static LegalNumericValues fromStrings(Collection<String> strings) {
        Set<BigDecimal> percentages = new LinkedHashSet<>();
        Set<BigDecimal> money = new LinkedHashSet<>();
        for (String text : strings) {
            collect(PERCENT, text, percentages, false);
            collect(MONEY, text, money, true);
        }
        return new LegalNumericValues(percentages, money);
    }

    private static void collect(
            Pattern pattern, String text, Set<BigDecimal> out, boolean monetary) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            BigDecimal value = decimal(matcher.group(1));
            if (monetary && matcher.group(2) != null) {
                value = value.multiply(new BigDecimal("10000"));
            }
            out.add(normalize(value));
        }
    }

    private static void collectStructuredAmounts(Object value, Set<BigDecimal> out) {
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, nested) -> {
                if (StructuredTextWalker.metadataKey(key)) return;
                if (moneyKey(key) && (nested instanceof Number || nested instanceof CharSequence)) {
                    Matcher matcher = PLAIN_NUMBER.matcher(String.valueOf(nested));
                    if (matcher.matches()) out.add(normalize(decimal(matcher.group(1))));
                }
                collectStructuredAmounts(nested, out);
            });
        } else if (value instanceof Collection<?> collection) {
            collection.forEach(nested -> collectStructuredAmounts(nested, out));
        } else if (value != null && value.getClass().isArray()) {
            for (int i = 0; i < Array.getLength(value); i++) {
                collectStructuredAmounts(Array.get(value, i), out);
            }
        }
    }

    private static boolean moneyKey(Object key) {
        String value = String.valueOf(key).replace("_", "").replace("-", "")
                .toLowerCase(Locale.ROOT);
        return value.contains("amount")
                || value.contains("money")
                || value.contains("compensation")
                || value.contains("damages")
                || value.contains("loss")
                || value.contains("fee")
                || value.contains("金额")
                || value.contains("数额")
                || value.contains("费用");
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value.replace(",", ""));
    }

    private static BigDecimal normalize(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        if (normalized.signum() == 0) return BigDecimal.ZERO;
        return normalized.scale() < 0 ? normalized.setScale(0) : normalized;
    }
}
