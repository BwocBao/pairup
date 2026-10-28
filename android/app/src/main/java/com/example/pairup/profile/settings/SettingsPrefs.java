package com.example.pairup.profile.settings;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Bộ nhớ cục bộ cho các màn con của Cài đặt.
 *
 * <p>TODO: thay bằng API đồng bộ cài đặt người dùng khi có backend.</p>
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
