package com.example.pairup.auth.forgot;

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
import androidx.lifecycle.ViewModelProvider;
import com.example.pairup.R;
import com.example.pairup.auth.login.LoginActivity;
import com.example.pairup.core.BaseActivity;

/**
 * Màn hình chính của luồng quên mật khẩu.
 *
 * <p>Activity chỉ giữ nút Back và {@code forgotFragmentContainer}; 3 bước là fragment:</p>
 * <ul>
 *     <li>Bước 1 - {@link ForgotPasswordEmailFragment}: nhập email đã đăng ký.</li>
 *     <li>Bước 2 - {@link ForgotPasswordCodeFragment}: nhập mã xác nhận 6 số.</li>
 *     <li>Bước 3 - {@link ForgotPasswordResetFragment}: đặt mật khẩu mới.</li>
 * </ul>
 *
 * <p>Các bước được add/hide (không dùng replace) để dữ liệu đã nhập vẫn còn khi quay lại.
 * Khi đổi mật khẩu xong, {@link ResetPasswordSuccessDialogFragment} hiển thị xác nhận.</p>
 */
public class ForgotPasswordActivity extends BaseActivity {

    public static final int STEP_EMAIL = 1;
    public static final int STEP_CODE = 2;
    public static final int STEP_RESET = 3;

    public static final String DIALOG_SUCCESS_TAG = "reset_password_success";

    private static final String STATE_CURRENT_STEP = "state_forgot_current_step";
    private static final String STATE_EMAIL = "state_forgot_email";
    private static final String STEP_TAG_PREFIX = "forgot_step_";

    private int currentStep = STEP_EMAIL;
    /** Email đã đăng ký do người dùng nhập ở bước 1. */
    private String email = "";
    private ForgotPasswordViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Khôi phục dữ liệu TRƯỚC khi setContentView: FragmentContainerView sẽ tạo view
        // cho các fragment được khôi phục ngay trong setContentView, và bước 2 cần email này.
        if (savedInstanceState != null) {
            currentStep = savedInstanceState.getInt(STATE_CURRENT_STEP, STEP_EMAIL);
            email = savedInstanceState.getString(STATE_EMAIL, "");
            if (email == null) {
                email = "";
            }
        }

        // ViewModel dùng chung 3 bước, tạo trước setContentView vì fragment được khôi phục sẽ lấy nó ngay khi dựng view.
        viewModel = new ViewModelProvider(this).get(ForgotPasswordViewModel.class);
        viewModel.restoreEmail(email);

        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

        setContentView(R.layout.activity_forgot_password);

        applyWindowInsets();

        findViewById(R.id.btnBack).setOnClickListener(v -> handleBack());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });

        if (savedInstanceState == null) {
            showStep(STEP_EMAIL);
        }
        // Ngược lại: FragmentManager đã tự khôi phục fragment, currentStep đã đọc từ bundle.
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_STEP, currentStep);
        outState.putString(STATE_EMAIL, email);
    }

    /** Email người dùng đã nhập ở bước 1 (bước 2 dùng để hiển thị email đã che). */
    public String getEmail() {
        return email;
    }

    /** Dữ liệu và lời gọi API của cả luồng (email, resetToken, trạng thái từng bước). */
    public ForgotPasswordViewModel getViewModel() {
        return viewModel;
    }

    /**
     * Bước 1 -> bước 2: lưu email và mở màn hình nhập mã xác nhận.
     * Nếu fragment bước 2 đã tồn tại (người dùng quay lại sửa email) thì xoá mã cũ.
     */
    public void submitEmail(String email) {
        this.email = email;

        Fragment codeStep = getSupportFragmentManager()
                .findFragmentByTag(STEP_TAG_PREFIX + STEP_CODE);
        if (codeStep instanceof ForgotPasswordCodeFragment) {
            ((ForgotPasswordCodeFragment) codeStep).resetForEmail(email);
        }

        showStep(STEP_CODE);
    }

    /** Bấm "Nhập lại" ở bước 2: quay về bước nhập email. */
    public void backToEmailStep() {
        showStep(STEP_EMAIL);
    }

    /** Bước 2 -> bước 3: mã hợp lệ, mở màn hình đặt mật khẩu mới. */
    public void goToResetStep() {
        showStep(STEP_RESET);
    }

    /** Bước 3 xong: hiển thị dialog xác nhận đổi mật khẩu thành công. */
    public void showResetSuccessDialog() {
        if (isFinishing() || getSupportFragmentManager().isStateSaved()) {
            return;
        }
        if (getSupportFragmentManager().findFragmentByTag(DIALOG_SUCCESS_TAG) != null) {
            return;
        }
        new ResetPasswordSuccessDialogFragment()
                .show(getSupportFragmentManager(), DIALOG_SUCCESS_TAG);
    }

    /**
     * Người dùng bấm OK ở dialog thành công: về màn đăng nhập và xóa mọi màn đang mở. Xóa hết vì server đã đăng xuất mọi thiết bị khi đặt lại
     * mật khẩu, nên nếu người dùng vào luồng này từ màn Đổi mật khẩu (đang đăng nhập) thì các màn phía sau không còn dùng được nữa.
     */
    public void onResetPasswordConfirmed() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void handleBack() {
        if (currentStep > STEP_EMAIL) {
            showStep(currentStep - 1);
        } else {
            finish();
        }
    }

    /** Hiển thị fragment của bước {@code step}. */
    private void showStep(int step) {
        if (step < STEP_EMAIL || step > STEP_RESET) {
            return;
        }

        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()) {
            return;
        }
        // Tránh trường hợp bấm quá nhanh làm 2 fragment cùng hiển thị.
        fragmentManager.executePendingTransactions();

        String targetTag = STEP_TAG_PREFIX + step;
        Fragment target = fragmentManager.findFragmentByTag(targetTag);

        FragmentTransaction transaction = fragmentManager.beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);

        if (target == null) {
            target = createFragmentForStep(step);
            transaction.add(R.id.forgotFragmentContainer, target, targetTag);
        } else if (target.isHidden()) {
            transaction.show(target);
        }

        for (int otherStep = STEP_EMAIL; otherStep <= STEP_RESET; otherStep++) {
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
    }

    private Fragment createFragmentForStep(int step) {
        switch (step) {
            case STEP_CODE:
                return new ForgotPasswordCodeFragment();
            case STEP_RESET:
                return new ForgotPasswordResetFragment();
            case STEP_EMAIL:
            default:
                return new ForgotPasswordEmailFragment();
        }
    }

    /**
     * Vẽ tràn viền nên đẩy nội dung xuống dưới status bar và tránh bàn phím ảo che ô nhập.
     */
    private void applyWindowInsets() {
        View root = findViewById(R.id.rootForgotPassword);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(0, systemBars.top, 0, Math.max(systemBars.bottom, ime.bottom));
            return windowInsets;
        });
    }
}
