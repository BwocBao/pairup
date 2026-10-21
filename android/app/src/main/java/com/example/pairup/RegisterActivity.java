package com.example.pairup;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import java.util.ArrayList;

/**
 * Màn hình chính của luồng đăng ký.
 *
 * <p>Activity chỉ giữ phần khung chung: nút Back, thanh tiến trình 3 đoạn và
 * {@code fragmentContainer}. Nội dung từng bước được tách thành 3 fragment:</p>
 * <ul>
 *     <li>Bước 1 - {@link RegisterStep1Fragment}: nhập thông tin tài khoản.</li>
 *     <li>Bước 2 - {@link RegisterStep2Fragment}: chọn trình độ tiếng Anh.</li>
 *     <li>Bước 3 - {@link RegisterStep3Fragment}: chọn mục tiêu và thời lượng luyện.</li>
 * </ul>
 *
 * <p>Các bước được add/hide (không dùng replace) để dữ liệu người dùng đã nhập ở
 * bước trước vẫn còn khi quay lại.</p>
 *
 * <p>Sau bước 3, {@link #completeRegistration(ArrayList, int)} mở
 * {@link RegisterCompleteActivity} - màn hình "Tạo tài khoản 4" (Figma 230:426) -
 * để tóm tắt lựa chọn của người dùng trước khi vào app.</p>
 */
public class RegisterActivity extends BaseActivity {

    public static final int STEP_1 = 1;
    public static final int STEP_2 = 2;
    public static final int STEP_3 = 3;

    private static final String STATE_CURRENT_STEP = "state_current_step";
    private static final String STATE_DISPLAY_NAME = "state_display_name";
    private static final String STATE_ENGLISH_LEVEL = "state_english_level";
    private static final String STEP_TAG_PREFIX = "register_step_";

    private final View[] stepIndicators = new View[3];
    private int currentStep = STEP_1;

    /** Tên người dùng lấy từ bước 1, dùng để tóm tắt ở màn hình hoàn tất. */
    private String displayName = "";
    /** Trình độ tiếng Anh lấy từ bước 2, dùng để tóm tắt ở màn hình hoàn tất. */
    private String englishLevel = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

        setContentView(R.layout.activity_register);

        stepIndicators[0] = findViewById(R.id.stepIndicator1);
        stepIndicators[1] = findViewById(R.id.stepIndicator2);
        stepIndicators[2] = findViewById(R.id.stepIndicator3);

        applyWindowInsets();

        ImageView btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> handleBack());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });

        if (savedInstanceState == null) {
            showStep(STEP_1);
        } else {
            // FragmentManager đã tự khôi phục các fragment, chỉ cần đồng bộ lại thanh tiến trình.
            currentStep = savedInstanceState.getInt(STATE_CURRENT_STEP, STEP_1);
            displayName = savedInstanceState.getString(STATE_DISPLAY_NAME, "");
            englishLevel = savedInstanceState.getString(STATE_ENGLISH_LEVEL, "");
            if (displayName == null) {
                displayName = "";
            }
            if (englishLevel == null) {
                englishLevel = "";
            }
            updateStepIndicator(currentStep);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_STEP, currentStep);
        outState.putString(STATE_DISPLAY_NAME, displayName);
        outState.putString(STATE_ENGLISH_LEVEL, englishLevel);
    }

    /**
     * Chuyển sang bước kế tiếp (dùng cho nút "Tiếp tục" ở các fragment).
     */
    public void goToNextStep() {
        if (currentStep < STEP_3) {
            showStep(currentStep + 1);
        }
    }

    /**
     * Quay lại bước trước (dùng cho nút Back / phím back của hệ thống).
     */
    public void goToPreviousStep() {
        if (currentStep > STEP_1) {
            showStep(currentStep - 1);
        }
    }

    public int getCurrentStep() {
        return currentStep;
    }

    /** Lưu tên người dùng nhập ở bước 1 để hiển thị ở màn hình hoàn tất. */
    public void setDisplayName(String displayName) {
        this.displayName = displayName != null ? displayName : "";
    }

    /** Lưu trình độ tiếng Anh chọn ở bước 2 để hiển thị ở màn hình hoàn tất. */
    public void setEnglishLevel(String englishLevel) {
        this.englishLevel = englishLevel != null ? englishLevel : "";
    }

    /**
     * Kết thúc 3 bước đăng ký: mở màn hình hoàn tất ("Tạo tài khoản 4")
     * và đóng luồng đăng ký để phím Back không quay lại form.
     */
    public void completeRegistration(ArrayList<String> goals, int dailyMinutes) {
        Intent intent = new Intent(this, RegisterCompleteActivity.class);
        intent.putExtra(RegisterCompleteActivity.EXTRA_DISPLAY_NAME, displayName);
        intent.putExtra(RegisterCompleteActivity.EXTRA_ENGLISH_LEVEL, englishLevel);
        intent.putStringArrayListExtra(RegisterCompleteActivity.EXTRA_GOALS, goals);
        intent.putExtra(RegisterCompleteActivity.EXTRA_DAILY_MINUTES, dailyMinutes);
        startActivity(intent);
        finish();
    }

    private void handleBack() {
        if (currentStep > STEP_1) {
            showStep(currentStep - 1);
        } else {
            finish();
        }
    }

    /**
     * Hiển thị fragment của bước {@code step} và cập nhật thanh tiến trình.
     */
    private void showStep(int step) {
        if (step < STEP_1 || step > STEP_3) {
            return;
        }

        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()) {
            return;
        }
        // Đảm bảo các fragment đã add trước đó thực sự vào FragmentManager
        // (tránh trường hợp bấm quá nhanh dẫn tới 2 fragment cùng hiển thị).
        fragmentManager.executePendingTransactions();

        String targetTag = STEP_TAG_PREFIX + step;
        Fragment target = fragmentManager.findFragmentByTag(targetTag);

        FragmentTransaction transaction = fragmentManager.beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);

        if (target == null) {
            target = createFragmentForStep(step);
            transaction.add(R.id.fragmentContainer, target, targetTag);
        } else if (target.isHidden()) {
            transaction.show(target);
        }

        for (int otherStep = STEP_1; otherStep <= STEP_3; otherStep++) {
            if (otherStep == step) {
                continue;
            }
            Fragment other = fragmentManager.findFragmentByTag(STEP_TAG_PREFIX + otherStep);
            if (other != null && !other.isHidden()) {
                transaction.hide(other);
            }
        }

        transaction.commitAllowingStateLoss();

        currentStep = step;
        updateStepIndicator(step);
    }

    private Fragment createFragmentForStep(int step) {
        switch (step) {
            case STEP_2:
                return new RegisterStep2Fragment();
            case STEP_3:
                return new RegisterStep3Fragment();
            case STEP_1:
            default:
                return new RegisterStep1Fragment();
        }
    }

    /**
     * Đoạn thứ i sáng khi đang ở bước {@code step >= i + 1} (giống thiết kế Figma).
     */
    private void updateStepIndicator(int step) {
        for (int i = 0; i < stepIndicators.length; i++) {
            stepIndicators[i].setBackgroundResource(
                    i < step ? R.drawable.bg_step_active : R.drawable.bg_step_inactive
            );
        }
    }

    /**
     * Vì activity vẽ tràn viền (edge-to-edge), đẩy nội dung xuống dưới status bar và
     * tránh bàn phím ảo che mất các ô nhập liệu.
     */
    private void applyWindowInsets() {
        View root = findViewById(R.id.rootRegister);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(0, systemBars.top, 0, Math.max(systemBars.bottom, ime.bottom));
            return windowInsets;
        });
    }
}
