package com.example.pairup.auth.register;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.pairup.R;
import com.example.pairup.main.MainActivity;
import java.util.ArrayList;

/**
 * Màn hình hoàn tất đăng ký ("Tạo tài khoản 4" - Figma 230:426).
 *
 * <p>Đây là màn hình kết quả của luồng 3 bước, không có nút Back hay thanh tiến trình.
 * Dữ liệu người dùng đã chọn ở các bước trước được truyền sang qua Intent extras và
 * hiển thị lại trong 4 card tóm tắt.</p>
 */
public class RegisterCompleteActivity extends AppCompatActivity {

    public static final String EXTRA_DISPLAY_NAME = "extra_display_name";
    public static final String EXTRA_ENGLISH_LEVEL = "extra_english_level";
    public static final String EXTRA_GOALS = "extra_goals";
    public static final String EXTRA_DAILY_MINUTES = "extra_daily_minutes";

    private static final int DEFAULT_DAILY_MINUTES = 10;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

        setContentView(R.layout.activity_register_complete);

        applyWindowInsets();
        bindSummary();
        setupListeners();
    }

    private void bindSummary() {
        Intent intent = getIntent();
        String displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME);
        String englishLevel = intent.getStringExtra(EXTRA_ENGLISH_LEVEL);
        ArrayList<String> goals = intent.getStringArrayListExtra(EXTRA_GOALS);
        int dailyMinutes = intent.getIntExtra(EXTRA_DAILY_MINUTES, DEFAULT_DAILY_MINUTES);

        TextView tvName = findViewById(R.id.tvValueName);
        TextView tvLevel = findViewById(R.id.tvValueLevel);
        TextView tvGoals = findViewById(R.id.tvValueGoals);
        TextView tvDuration = findViewById(R.id.tvValueDuration);

        tvName.setText(orFallback(displayName));
        tvLevel.setText(orFallback(englishLevel));
        tvGoals.setText(goals == null || goals.isEmpty()
                ? getString(R.string.register_complete_empty)
                : TextUtils.join(", ", goals));
        tvDuration.setText(getString(R.string.register_complete_duration_value, dailyMinutes));
    }

    private String orFallback(String value) {
        return value == null || value.trim().isEmpty()
                ? getString(R.string.register_complete_empty)
                : value;
    }

    private void setupListeners() {
        findViewById(R.id.btnStart).setOnClickListener(v -> openMainScreen());

        // Đăng ký đã hoàn tất nên phím Back cũng đi thẳng vào app,
        // không quay lại form đăng ký nữa.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                openMainScreen();
            }
        });
    }

    private void openMainScreen() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
    }

    /**
     * Vẽ tràn viền (edge-to-edge) nên đẩy nội dung xuống dưới status bar và lên trên
     * thanh điều hướng hệ thống.
     */
    private void applyWindowInsets() {
        View root = findViewById(R.id.rootRegisterComplete);
        // Giữ padding gốc trong layout, chỉ cộng thêm phần bị status bar / nav bar che.
        final int basePaddingLeft = root.getPaddingLeft();
        final int basePaddingTop = root.getPaddingTop();
        final int basePaddingRight = root.getPaddingRight();
        final int basePaddingBottom = root.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(
                    basePaddingLeft,
                    basePaddingTop + systemBars.top,
                    basePaddingRight,
                    basePaddingBottom + systemBars.bottom
            );
            return windowInsets;
        });
    }
}
