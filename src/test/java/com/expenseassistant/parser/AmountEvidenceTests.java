package com.expenseassistant.parser;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AmountEvidenceTests {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            bún ba chục                     | 30000
            trà sữa hai lăm nghìn           | 25000
            trà sữa hai mươi lăm nghìn      | 25000
            tra sua hai lam nghin           | 25000
            taxi hai trăm rưỡi              | 250000
            taxi trăm rưỡi                  | 150000
            mạng hai trăm hai               | 220000
            ba trăm linh năm nghìn          | 305000
            năm trăm ngàn                   | 500000
            mười hai triệu rưỡi             | 12500000
            một triệu hai                   | 1200000
            một triệu hai trăm              | 1200000
            hai triệu ba trăm nghìn         | 2300000
            triệu rưỡi                      | 1500000
            củ rưỡi                         | 1500000
            2 củ 3                          | 2300000
            2 củ rưỡi                       | 2500000
            1.5 củ                          | 1500000
            ba củ                           | 3000000
            3 lít                           | 300000
            hai xị                          | 200000
            50 cành                         | 50000
            3 trăm                          | 300000
            5 chục                          | 50000
            ăn trưa 45k                     | 45000
            mua giày 1tr2                   | 1200000
            45.000                          | 45000
            mười lăm                        | 15000
            hai tỷ                          | 2000000000
            chục nghìn                      | 10000
            mười nghìn                      | 10000
            hai trăm mười hai nghìn         | 212000
            trăm lẻ năm nghìn               | 105000
            trăm linh                       | 100000
            2,25 củ                         | 2250000
            ba mươi nghìn hai tô            | 30000
            2 củ 3 triệu                    | 2000000
            nước 1.5 lon ba chục            | 30000
            hai triệu rưởi                  | 2500000
            món k rõ, năm chục              | 50000
            tiền tỷ, trả ba trăm            | 300000
            """)
    void findsAmount(String message, long amount) {
        assertThat(AmountEvidence.find(message)).containsEntry(amount, 1);
    }

    @Test
    void doesNotFindPartsOfANumber() {
        assertThat(AmountEvidence.find("trà sữa hai lăm nghìn")).containsOnlyKeys(25_000L);
        assertThat(AmountEvidence.find("lương mười hai triệu rưỡi")).containsOnlyKeys(12_500_000L);
    }

    @Test
    void countsPlaces() {
        assertThat(AmountEvidence.find("bún ba chục, phở ba chục, cơm 30k")).containsEntry(30_000L, 3);
        assertThat(AmountEvidence.find("hôm nay trời đẹp ghê")).isEmpty();
        assertThat(AmountEvidence.find("nghìn trùng xa cách, đổi 1.5")).isEmpty();
        assertThat(AmountEvidence.find("vài triệu")).isEmpty();
    }
}
