package com.expenseassistant.evaluation;

import com.expenseassistant.parser.ParseResult.Understood;
import com.expenseassistant.parser.ParsedEntry;
import com.expenseassistant.parser.Period;
import com.expenseassistant.parser.Reading;
import com.expenseassistant.parser.StatisticsQuestion;
import java.util.stream.Collectors;

/** One line with every checked field, so an answer is right when the lines are equal. */
final class ReadingText {

    static final String NOTHING_RECORDED = "Không ghi";

    private ReadingText() {
    }

    static String of(Reading reading) {
        return switch (reading) {
            case Reading.Entries entries when entries.result() instanceof Understood understood ->
                    understood.entries().stream().map(ReadingText::entry).collect(Collectors.joining("; "));
            case Reading.Question asked -> question(asked.question());
            default -> NOTHING_RECORDED;
        };
    }

    private static String entry(ParsedEntry entry) {
        return "%d %s %s %s".formatted(
                entry.amount(), entry.date(), entry.category().getType(), entry.category().getName());
    }

    private static String question(StatisticsQuestion question) {
        return question.kind() + " " + period(question.period())
                + (question.comparedWith() == null ? "" : " " + period(question.comparedWith()))
                + " " + question.type()
                + (question.category() == null ? "" : " " + question.category().getName());
    }

    private static String period(Period period) {
        return period.from() + ".." + period.to();
    }
}
