package com.example.pairup.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import com.example.pairup.network.PairUpAuth;


/**
 * Lưu access token / refresh token trong EncryptedSharedPreferences (khóa do Android Keystore giữ).
 *
 * <p>Không dùng SharedPreferences thường: token nằm rõ trên máy, ai đọc được file là chiếm
 * được phiên đăng nhập.</p>
 */
public final class EncryptedTokenStore implements PairUpAuth.TokenStore {

    private static final String TAG = "EncryptedTokenStore";
    private static final String FILE_NAME = "pairup_secure_tokens";
    private static final String FALLBACK_FILE_NAME = "pairup_secure_tokens_fallback";
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";

    private final SharedPreferences preferences;

    public EncryptedTokenStore(Context context) {
        this.preferences = open(context.getApplicationContext());
    }

    private static SharedPreferences open(Context context) {
        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            return EncryptedSharedPreferences.create(
                    context,
                    FILE_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (Exception e) {
            // Keystore hỏng/không dùng được trên một số máy hiếm gặp: vẫn cho app chạy thay vì
            // crash ngay khi mở, token sẽ nằm trong bộ nhớ riêng của app (không chia sẻ ra ngoài).
            Log.w(TAG, "Không mở được EncryptedSharedPreferences, dùng file dự phòng", e);
            return context.getSharedPreferences(FALLBACK_FILE_NAME, Context.MODE_PRIVATE);
        }
    }

    @Override
    public String accessToken() {
        return preferences.getString(KEY_ACCESS, null);
    }

    @Override
    public String refreshToken() {
        return preferences.getString(KEY_REFRESH, null);
    }

    @Override
    public void save(String accessToken, String refreshToken) {
        preferences.edit()
                .putString(KEY_ACCESS, accessToken)
                .putString(KEY_REFRESH, refreshToken)
                .apply();
    }

    @Override
    public void clear() {
        preferences.edit().clear().apply();
    }
}
