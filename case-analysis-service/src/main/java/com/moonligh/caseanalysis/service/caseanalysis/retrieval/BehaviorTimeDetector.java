package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** 只从已确认案情文本提取明确年份，用于决定是否补检历史法规候选。 */
public final class BehaviorTimeDetector {

    private static final Pattern YEAR = Pattern.compile("(?<!\\d)((?:19|20)\\d{2})(?!\\d)");
    private static final Pattern DATE = Pattern.compile(
            "(?<!\\d)((?:19|20)\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})(?:日)?");

    private BehaviorTimeDetector() {}

    public static OptionalInt earliestPastYear(CaseAnalysisSessionDocument doc) {
        return earliestPastBehaviorDate(doc).map(d -> OptionalInt.of(d.getYear())).orElseGet(OptionalInt::empty);
    }

    /** 精确日期优先；只有年份时保守取该年 1 月 1 日，避免把同年稍后施行的法误判为已施行。 */
    public static Optional<LocalDate> earliestPastBehaviorDate(CaseAnalysisSessionDocument doc) {
        if (doc == null) return Optional.empty();
        List<String> sources = new ArrayList<>();
        if (doc.getSync() != null) {
            sources.add(doc.getSync().getSummary());
            sources.addAll(doc.getSync().getAttachmentDigest() == null ? List.of() : doc.getSync().getAttachmentDigest());
        }
        if (doc.getOrganize() != null) sources.addAll(doc.getOrganize().getFacts() == null ? List.of() : doc.getOrganize().getFacts());
        int current = Year.now().getValue();
        LocalDate earliestExactDate = null;
        LocalDate earliestYearOnly = null;
        for (String source : sources) {
            if (!StringUtils.hasText(source)) continue;
            Matcher dateMatcher = DATE.matcher(source);
            while (dateMatcher.find()) {
                try {
                    LocalDate date = LocalDate.of(
                            Integer.parseInt(dateMatcher.group(1)),
                            Integer.parseInt(dateMatcher.group(2)),
                            Integer.parseInt(dateMatcher.group(3)));
                    if (date.getYear() >= 1990 && date.getYear() < current
                            && (earliestExactDate == null || date.isBefore(earliestExactDate))) {
                        earliestExactDate = date;
                    }
                } catch (RuntimeException ignored) {
                    // 非法日期不作为法律适用时间依据。
                }
            }
            Matcher matcher = YEAR.matcher(source);
            while (matcher.find()) {
                int year = Integer.parseInt(matcher.group(1));
                LocalDate date = LocalDate.of(year, 1, 1);
                if (year >= 1990 && year < current
                        && (earliestYearOnly == null || date.isBefore(earliestYearOnly))) {
                    earliestYearOnly = date;
                }
            }
        }
        return Optional.ofNullable(earliestExactDate != null ? earliestExactDate : earliestYearOnly);
    }
}
