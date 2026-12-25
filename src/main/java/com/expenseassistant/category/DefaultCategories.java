package com.expenseassistant.category;

import java.util.List;

/**
 * Categories every new user starts with. Names and keywords are shown to or typed by
 * Vietnamese users, so they stay in Vietnamese.
 */
public final class DefaultCategories {

    private DefaultCategories() {
    }

    public static List<Category> forUser(Long userId) {
        return List.of(
                new Category(userId, "Ăn uống", EntryType.EXPENSE,
                        List.of("ăn", "uống", "đồ ăn", "cà phê", "cafe", "trà", "trà sữa", "nước", "bún", "phở",
                                "cơm", "bánh", "bánh mì", "nhậu", "grabfood", "shopeefood"),
                        false),
                new Category(userId, "Đi lại", EntryType.EXPENSE,
                        List.of("xăng", "grab", "taxi", "xe buýt", "xe ôm", "gửi xe", "sửa xe", "vé xe", "vé tàu",
                                "vé máy bay"),
                        false),
                new Category(userId, "Mua sắm", EntryType.EXPENSE,
                        List.of("mua", "giày", "quần áo", "điện thoại", "shopee", "lazada"),
                        false),
                new Category(userId, "Hóa đơn", EntryType.EXPENSE,
                        List.of("tiền điện", "tiền nước", "tiền nhà", "tiền mạng", "internet", "wifi"),
                        false),
                new Category(userId, "Khác", EntryType.EXPENSE, List.of(), true),
                new Category(userId, "Lương", EntryType.INCOME,
                        List.of("lương", "nhận lương", "thưởng", "nhận thưởng"),
                        false),
                new Category(userId, "Thu khác", EntryType.INCOME,
                        List.of("nhận tiền", "nhận từ", "được cho", "được tặng", "hoàn tiền", "tiền lãi", "bán"),
                        true));
    }
}
