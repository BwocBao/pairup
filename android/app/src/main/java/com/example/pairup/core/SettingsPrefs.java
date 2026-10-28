package com.example.pairup.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Bộ nhớ cục bộ cho các tùy chọn của người dùng (Cài đặt, Gia sư AI...).
 *
 * <p>Dùng chung ở nhiều chức năng nên nằm trong {@code core/}, không thuộc riêng
 * {@code profile/}. TODO: thay bằng API đồng bộ cài đặt người dùng khi có backend.</p>
 */
public final class SettingsPrefs {

    /** Tên file SharedPreferences dùng chung cho các màn Cài đặt. */
    public static final String NAME = "pairup_settings";

    private SettingsPrefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}
