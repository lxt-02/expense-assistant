package com.expenseassistant.common;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Vietnamese spelling of amounts. */
public final class Money {

    private Money() {
    }

    /** 45000 becomes "45.000 đ". */
    public static String format(long amount) {
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.GERMANY)).format(amount) + " đ";
    }
}
