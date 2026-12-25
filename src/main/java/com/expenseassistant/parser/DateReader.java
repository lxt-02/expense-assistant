package com.expenseassistant.parser;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

/** Finds dates such as "hôm qua" and 20/12 in a lower-case text. */
final class DateReader {

    /** {@code date} is null when the text is not a real date, such as 31/2. */
    record FoundDate(int start, int end, LocalDate date) {
    }

    private static final String PART_OF_DAY = "(?<=sáng|trưa|chiều|tối|đêm)";
    private static final VietnamesePattern TODAY =
            VietnamesePattern.of("(?<!\\p{L})hôm nay(?!\\p{L})|" + PART_OF_DAY + " nay(?!\\p{L})");
    private static final VietnamesePattern YESTERDAY =
            VietnamesePattern.of("(?<!\\p{L})(?:hôm|bữa) qua(?!\\p{L})|" + PART_OF_DAY + " qua(?!\\p{L})");
    private static final VietnamesePattern TWO_DAYS_AGO =
            VietnamesePattern.of("(?<!\\p{L})(?:hôm|bữa) kia(?!\\p{L})");
    // "1/2 kg" is half a kilogram, not the first of February
    private static final VietnamesePattern DAY_AND_MONTH = VietnamesePattern.of(
            "(?<![\\p{L}\\p{N}/])(?:ngày\\s+)?(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?"
                    + "(?![\\p{L}\\p{N}/])(?!\\s*(?:kg|ký|cân|con|lít|suất)(?!\\p{L}))");

    private DateReader() {
    }

    static List<FoundDate> read(String text, boolean accented, LocalDate today) {
        List<FoundDate> dates = new ArrayList<>();
        addAll(dates, TODAY.matcher(text, accented), today);
        addAll(dates, YESTERDAY.matcher(text, accented), today.minusDays(1));
        addAll(dates, TWO_DAYS_AGO.matcher(text, accented), today.minusDays(2));

        Matcher matcher = DAY_AND_MONTH.matcher(text, accented);
        while (matcher.find()) {
            int day = Integer.parseInt(matcher.group(1));
            int month = Integer.parseInt(matcher.group(2));
            LocalDate date = matcher.group(3) == null
                    ? latestPast(day, month, today)
                    : dateOrNull(fullYear(matcher.group(3)), month, day);
            dates.add(new FoundDate(matcher.start(), matcher.end(), date));
        }
        return dates;
    }

    private static void addAll(List<FoundDate> dates, Matcher matcher, LocalDate date) {
        while (matcher.find()) {
            dates.add(new FoundDate(matcher.start(), matcher.end(), date));
        }
    }

    /** Without a year, the date is the most recent one that is not in the future. */
    private static LocalDate latestPast(int day, int month, LocalDate today) {
        LocalDate thisYear = dateOrNull(today.getYear(), month, day);
        if (thisYear != null && !thisYear.isAfter(today)) {
            return thisYear;
        }
        return dateOrNull(today.getYear() - 1, month, day);
    }

    private static int fullYear(String year) {
        int value = Integer.parseInt(year);
        return year.length() == 2 ? 2000 + value : value;
    }

    private static LocalDate dateOrNull(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException exception) {
            return null;
        }
    }
}
