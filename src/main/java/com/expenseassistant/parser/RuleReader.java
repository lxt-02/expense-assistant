package com.expenseassistant.parser;

import com.expenseassistant.category.Category;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/** Reads a message with the Java rules only (SRS 7.1). */
@Component
public class RuleReader {

    private final MessageParser messageParser;
    private final QuestionReader questionReader;

    public RuleReader(MessageParser messageParser, QuestionReader questionReader) {
        this.messageParser = messageParser;
        this.questionReader = questionReader;
    }

    public Reading read(String text, LocalDate today, List<Category> categories) {
        var question = questionReader.read(text, today, categories);
        if (question.isPresent()) {
            return new Reading.Question(question.get());
        }
        ParseResult result = messageParser.parse(text, today, categories);
        if (!(result instanceof ParseResult.NotUnderstood)) {
            return new Reading.Entries(result);
        }
        return questionReader.isQuestion(text) ? new Reading.UnsupportedQuestion() : new Reading.NotUnderstood();
    }
}
