package com.expenseassistant.parser;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShortMessageReaderTests {

    @ParameterizedTest
    @ValueSource(strings = {"đúng", "Đúng rồi!", "ừ", "ok nhé", "phải", "dung", "dung roi"})
    void readsYes(String message) {
        ShortMessageReader reader = ShortMessageReader.of(message);
        assertThat(reader.isYes()).isTrue();
        assertThat(reader.isNo()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"không", "Không phải.", "ko", "k", "sai rồi", "khong"})
    void readsNo(String message) {
        ShortMessageReader reader = ShortMessageReader.of(message);
        assertThat(reader.isNo()).isTrue();
        assertThat(reader.isYes()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"hủy", "Huỷ", "huy", "hủy khoản vừa rồi", "xóa đi"})
    void readsCancel(String message) {
        assertThat(ShortMessageReader.of(message).isCancel()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"sửa 50k, 50000", "Sửa thành 1tr2, 1200000", "sửa lại 45.000đ, 45000", "sua 50k, 50000"})
    void readsEdit(String message, long amount) {
        ShortMessageReader reader = ShortMessageReader.of(message);
        assertThat(reader.isEdit()).isTrue();
        assertThat(reader.editAmount()).contains(amount);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sửa", "sửa 50"})
    void readsEditWithoutClearAmount(String message) {
        ShortMessageReader reader = ShortMessageReader.of(message);
        assertThat(reader.isEdit()).isTrue();
        assertThat(reader.editAmount()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "50k | 50000", "50 | 50000", "không, 50k | 50000", "là 50k | 50000", "50 nghìn | 50000"})
    void readsAmount(String message, long amount) {
        assertThat(ShortMessageReader.of(message).amount()).contains(amount);
    }

    @ParameterizedTest
    @CsvSource({"2, 2", "số 2, 2", "khoản số 12, 12"})
    void readsLineNumber(String message, int line) {
        assertThat(ShortMessageReader.of(message).lineNumber()).hasValue(line);
    }

    @Test
    void leavesNormalMessagesAlone() {
        for (String message : new String[] {
                "sửa xe 200k", "hủy vé xem phim 200k", "đúng giá 50k", "không khí 2", "sữa 50k", "ăn trưa 45k"}) {
            ShortMessageReader reader = ShortMessageReader.of(message);
            assertThat(reader.isYes() || reader.isNo() || reader.isCancel() || reader.isEdit()).as(message).isFalse();
            assertThat(reader.amount()).as(message).isEmpty();
            assertThat(reader.lineNumber()).as(message).isEmpty();
        }
    }
}
