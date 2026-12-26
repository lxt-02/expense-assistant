package com.expenseassistant.parser;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;

/** A range of days with the name people use for it. Weeks start on Monday (BR-08). */
public record Period(String name, LocalDate from, LocalDate to) {

    public static Period day(String name, LocalDate date) {
        return new Period(name, date, date);
    }

    public static Period today(LocalDate today) {
        return day("hôm nay", today);
    }

    public static Period yesterday(LocalDate today) {
        return day("hôm qua", today.minusDays(1));
    }

    public static Period thisWeek(LocalDate today) {
        return week("tuần này", today);
    }

    public static Period lastWeek(LocalDate today) {
        return week("tuần trước", today.minusWeeks(1));
    }

    public static Period thisMonth(LocalDate today) {
        return month("tháng này", YearMonth.from(today));
    }

    public static Period lastMonth(LocalDate today) {
        return month("tháng trước", YearMonth.from(today).minusMonths(1));
    }

    public static Period thisYear(LocalDate today) {
        return new Period("năm nay", today.withDayOfYear(1), today.with(TemporalAdjusters.lastDayOfYear()));
    }

    /** Without a year, the most recent month with this number. */
    public static Period monthNumber(int number, LocalDate today) {
        YearMonth current = YearMonth.from(today);
        YearMonth month = current.withMonth(number);
        return month(month.isAfter(current) ? month.minusYears(1) : month);
    }

    public static Period month(YearMonth month) {
        return month("tháng %d/%d".formatted(month.getMonthValue(), month.getYear()), month);
    }

    /** The period of the same length that ends before this one. */
    Period previous(LocalDate today) {
        if (equals(thisMonth(today))) {
            return lastMonth(today);
        }
        if (equals(thisWeek(today))) {
            return lastWeek(today);
        }
        if (equals(today(today))) {
            return yesterday(today);
        }
        if (from.equals(to)) {
            return day("ngày trước đó", from.minusDays(1));
        }
        if (to.equals(from.plusDays(6))) {
            return week("tuần trước đó", from.minusWeeks(1));
        }
        if (to.equals(YearMonth.from(from).atEndOfMonth())) {
            return month(YearMonth.from(from).minusMonths(1));
        }
        return new Period("năm trước đó", from.minusYears(1), to.minusYears(1));
    }

    private static Period week(String name, LocalDate date) {
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return new Period(name, monday, monday.plusDays(6));
    }

    private static Period month(String name, YearMonth month) {
        return new Period(name, month.atDay(1), month.atEndOfMonth());
    }
}
