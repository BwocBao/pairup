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
 * <p>Activity chỉ giữ phần khung chung: nút Back, thanh tiến trình 4 đoạn và
 * {@code fragmentContainer}. Nội dung từng bước được tách thành 4 fragment:</p>
 * <ul>
 *     <li>Bước 1 - {@link RegisterStep1Fragment}: nhập thông tin tài khoản.</li>
 *     <li>Bước 2 - {@link RegisterVerifyFragment}: nhập mã 6 số xác nhận email ở bước 1.</li>
 *     <li>Bước 3 - {@link RegisterStep2Fragment}: chọn trình độ tiếng Anh.</li>
 *     <li>Bước 4 - {@link RegisterStep3Fragment}: chọn mục tiêu và thời lượng luyện.</li>
 * </ul>
 *
 * <p>Các bước được add/hide (không dùng replace) để dữ liệu người dùng đã nhập ở
 * bước trước vẫn còn khi quay lại.</p>
 *
 * <p>Sau bước 4, {@link #completeRegistration(ArrayList, int)} mở
 * {@link RegisterCompleteActivity} - màn hình "Tạo tài khoản 4" (Figma 230:426) -
 * để tóm tắt lựa chọn của người dùng trước khi vào app.</p>
 */
public class RegisterActivity extends BaseActivity {

    /** Bước 1: nhập tên, email, ngôn ngữ, mật khẩu. */
    public static final int STEP_ACCOUNT = 1;
    /** Bước 2: nhập mã xác nhận email đã nhập ở bước 1. */
    public static final int STEP_VERIFY = 2;
    /** Bước 3: chọn trình độ tiếng Anh (RegisterStep2Fragment). */
    public static final int STEP_LEVEL = 3;
    /** Bước 4: chọn mục tiêu và thời lượng luyện (RegisterStep3Fragment). */
    public static final int STEP_GOALS = 4;

    private static final String STATE_CURRENT_STEP = "state_current_step";
    private static final String STATE_DISPLAY_NAME = "state_display_name";
    private static final String STATE_ENGLISH_LEVEL = "state_english_level";
    private static final String STATE_EMAIL = "state_email";
    private static final String STEP_TAG_PREFIX = "register_step_";

    private final View[] stepIndicators = new View[4];
    private int currentStep = STEP_ACCOUNT;

    /** Tên người dùng lấy từ bước 1, dùng để tóm tắt ở màn hình hoàn tất. */
    private String displayName = "";
    /** Trình độ tiếng Anh lấy từ bước 3, dùng để tóm tắt ở màn hình hoàn tất. */
    private String englishLevel = "";
    /** Email nhập ở bước 1, dùng để hiển thị (đã che) ở bước xác nhận. */
    private String email = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Khôi phục dữ liệu TRƯỚC khi setContentView: FragmentContainerView tạo view cho các
        // fragment được khôi phục ngay trong setContentView, và bước xác nhận cần email này.
        if (savedInstanceState != null) {
            currentStep = savedInstanceState.getInt(STATE_CURRENT_STEP, STEP_ACCOUNT);
            displayName = savedInstanceState.getString(STATE_DISPLAY_NAME, "");
            englishLevel = savedInstanceState.getString(STATE_ENGLISH_LEVEL, "");
            email = savedInstanceState.getString(STATE_EMAIL, "");
            if (displayName == null) {
                displayName = "";
            }
            if (englishLevel == null) {
                englishLevel = "";
            }
            if (email == null) {
                email = "";
            }
        }

        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

        setContentView(R.layout.activity_register);

        stepIndicators[0] = findViewById(R.id.stepIndicator1);
        stepIndicators[1] = findViewById(R.id.stepIndicator2);
        stepIndicators[2] = findViewById(R.id.stepIndicator3);
        stepIndicators[3] = findViewById(R.id.stepIndicator4);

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
            showStep(STEP_ACCOUNT);
        } else {
            // FragmentManager đã tự khôi phục các fragment, chỉ cần đồng bộ lại thanh tiến trình.
            updateStepIndicator(currentStep);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_STEP, currentStep);
        outState.putString(STATE_DISPLAY_NAME, displayName);
        outState.putString(STATE_ENGLISH_LEVEL, englishLevel);
        outState.putString(STATE_EMAIL, email);
    }

    /**
     * Chuyển sang bước kế tiếp (dùng cho nút "Tiếp tục" ở các fragment).
     */
    public void goToNextStep() {
        if (currentStep < STEP_GOALS) {
            showStep(currentStep + 1);
        }
    }

    /**
     * Quay lại bước trước (dùng cho nút Back / phím back của hệ thống).
     */
    public void goToPreviousStep() {
        if (currentStep > STEP_ACCOUNT) {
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

    /** Lưu trình độ tiếng Anh chọn ở bước 3 để hiển thị ở màn hình hoàn tất. */
    public void setEnglishLevel(String englishLevel) {
        this.englishLevel = englishLevel != null ? englishLevel : "";
    }

    /** Email người dùng nhập ở bước 1 (bước xác nhận dùng để hiển thị email đã che). */
    public String getEmail() {
        return email;
    }

    /**
     * Bước 1 -> bước xác nhận: lưu email và mở màn hình nhập mã.
     * Nếu fragment xác nhận đã tồn tại (người dùng quay lại sửa email) thì xoá mã cũ.
     */
    public void submitAccountInfo(String email) {
        this.email = email != null ? email : "";

        Fragment verifyStep = getSupportFragmentManager()
                .findFragmentByTag(STEP_TAG_PREFIX + STEP_VERIFY);
        if (verifyStep instanceof RegisterVerifyFragment) {
            ((RegisterVerifyFragment) verifyStep).resetForEmail(this.email);
        }

        showStep(STEP_VERIFY);
    }

    /** Bấm "Nhập lại" ở bước xác nhận: quay về bước 1 để sửa email. */
    public void backToAccountStep() {
        showStep(STEP_ACCOUNT);
    }

    /**
     * Kết thúc 4 bước đăng ký: mở màn hình hoàn tất ("Tạo tài khoản 4")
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
        if (currentStep > STEP_ACCOUNT) {
            showStep(currentStep - 1);
        } else {
            finish();
        }
    }

    /**
     * Hiển thị fragment của bước {@code step} và cập nhật thanh tiến trình.
     */
    private void showStep(int step) {
        if (step < STEP_ACCOUNT || step > STEP_GOALS) {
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

        for (int otherStep = STEP_ACCOUNT; otherStep <= STEP_GOALS; otherStep++) {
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
            case STEP_VERIFY:
                return new RegisterVerifyFragment();
            case STEP_LEVEL:
                return new RegisterStep2Fragment();
            case STEP_GOALS:
                return new RegisterStep3Fragment();
            case STEP_ACCOUNT:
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
