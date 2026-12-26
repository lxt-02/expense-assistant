package com.expenseassistant.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PersonalDataTests {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            chuyển cho 0912345678 hai trăm      | chuyển cho [số điện thoại] hai trăm
            gọi 0912 345 678 nhé                | gọi [số điện thoại] nhé
            gọi +84912345678                    | gọi [số điện thoại]
            chuyển 500k vào 19034567890123 VCB  | chuyển 500k vào [số tài khoản] VCB
            thẻ 9704 1234 5678 9012 mất 2 củ    | thẻ [số tài khoản] mất 2 củ
            gửi lan.nguyen@example.com 50 cành  | gửi [email] 50 cành
            mua đất 100000000                   | mua đất 100000000
            mua nhà 1.500.000.000 hôm 20/12     | mua nhà 1.500.000.000 hôm 20/12
            ăn trưa 45000, đổ xăng 70k          | ăn trưa 45000, đổ xăng 70k
            """)
    void masksNumbersOfPeopleButKeepsAmounts(String message, String expected) {
        assertThat(PersonalData.mask(message)).isEqualTo(expected);
    }
}
