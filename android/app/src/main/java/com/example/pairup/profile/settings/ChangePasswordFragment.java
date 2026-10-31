package com.example.pairup.profile.settings;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.auth.forgot.ForgotPasswordActivity;
import com.example.pairup.core.PasswordRules;
import com.example.pairup.auth.forgot.ResetPasswordSuccessDialogFragment;

/**
 * Màn Đổi mật khẩu trong Cài đặt - Figma 245:1238.
 *
 * <p>Ba ô mật khẩu (hiện tại / mới / nhập lại) đều có nút hiện-ẩn. Ba điều kiện của
 * mật khẩu mới được cập nhật ngay khi nhập. Khi hợp lệ, dialog "Đổi mật khẩu thành
 * công" của luồng quên mật khẩu ({@link ResetPasswordSuccessDialogFragment}) được
 * dùng lại; bấm OK ở dialog thì quay về Cài đặt.</p>
 */
public class ChangePasswordFragment extends Fragment {

    private static final String DIALOG_SUCCESS_TAG = "change_password_success";

    private EditText etCurrentPassword;
    private EditText etNewPassword;
    private EditText etConfirmPassword;
    private Button btnUpdate;
    private ChangePasswordViewModel viewModel;
    private ImageView ivRuleLength;
    private ImageView ivRuleCase;
    private ImageView ivRuleDigit;

    private boolean isCurrentPasswordVisible = false;
    private boolean isNewPasswordVisible = false;
    private boolean isConfirmPasswordVisible = false;

    public ChangePasswordFragment() {
        super(R.layout.fragment_change_password);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        etCurrentPassword = view.findViewById(R.id.etCurrentPassword);
        etNewPassword = view.findViewById(R.id.etNewPassword);
        etConfirmPassword = view.findViewById(R.id.etConfirmPassword);
        ivRuleLength = view.findViewById(R.id.ivRuleLength);
        ivRuleCase = view.findViewById(R.id.ivRuleCase);
        ivRuleDigit = view.findViewById(R.id.ivRuleDigit);

        bindFieldFocus(view, R.id.fieldCurrentPassword, etCurrentPassword);
        bindFieldFocus(view, R.id.fieldNewPassword, etNewPassword);
        bindFieldFocus(view, R.id.fieldConfirmPassword, etConfirmPassword);

        ImageView btnToggleCurrentPassword = view.findViewById(R.id.btnToggleCurrentPassword);
        ImageView btnToggleNewPassword = view.findViewById(R.id.btnToggleNewPassword);
        ImageView btnToggleConfirmPassword = view.findViewById(R.id.btnToggleConfirmPassword);

        btnToggleCurrentPassword.setOnClickListener(v ->
                isCurrentPasswordVisible = togglePassword(
                        etCurrentPassword, btnToggleCurrentPassword, isCurrentPasswordVisible));

        btnToggleNewPassword.setOnClickListener(v ->
                isNewPasswordVisible = togglePassword(
                        etNewPassword, btnToggleNewPassword, isNewPasswordVisible));

        btnToggleConfirmPassword.setOnClickListener(v ->
                isConfirmPasswordVisible = togglePassword(
                        etConfirmPassword, btnToggleConfirmPassword, isConfirmPasswordVisible));

        etNewPassword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                renderRules(s.toString());
            }
        });

        viewModel = new ViewModelProvider(this).get(ChangePasswordViewModel.class);
        btnUpdate = view.findViewById(R.id.btnUpdatePassword);
        btnUpdate.setOnClickListener(v -> submit());
        observeViewModel();

        // Người dùng quên mật khẩu hiện tại -> mở luồng quên mật khẩu đã có.
        view.findViewById(R.id.tvForgotPassword).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ForgotPasswordActivity.class)));

        // Bấm OK ở dialog thành công thì đóng màn Đổi mật khẩu.
        getParentFragmentManager().setFragmentResultListener(
                ResetPasswordSuccessDialogFragment.RESULT_KEY,
                getViewLifecycleOwner(),
                (requestKey, result) -> navController.navigateUp());

        applyImeInsets(view);
        renderRules("");
    }

    private void submit() {
        String currentPassword = getText(etCurrentPassword);
        String newPassword = getText(etNewPassword);
        String confirmPassword = getText(etConfirmPassword);

        if (currentPassword.isEmpty()) {
            showMessage(R.string.change_password_current_required);
            etCurrentPassword.requestFocus();
            return;
        }

        if (newPassword.isEmpty()) {
            showMessage(R.string.change_password_new_required);
            etNewPassword.requestFocus();
            return;
        }

        if (!PasswordRules.meetsAll(newPassword)) {
            showMessage(R.string.change_password_weak);
            etNewPassword.requestFocus();
            return;
        }

        if (!newPassword.equals(confirmPassword)) {
            showMessage(R.string.change_password_mismatch);
            etConfirmPassword.requestFocus();
            return;
        }

        viewModel.changePassword(currentPassword, newPassword);
    }

    private void observeViewModel() {
        viewModel.getBusy().observe(getViewLifecycleOwner(), busy -> {
            boolean running = Boolean.TRUE.equals(busy);
            btnUpdate.setEnabled(!running);
            btnUpdate.setText(running ? R.string.change_password_submitting : R.string.change_password_submit);
        });

        viewModel.getSuccess().observe(getViewLifecycleOwner(), event -> {
            if (event.getContentIfNotHandled() != null) {
                showSuccessDialog();
            }
        });

        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showSuccessDialog() {
        if (getParentFragmentManager().isStateSaved()
                || getParentFragmentManager().findFragmentByTag(DIALOG_SUCCESS_TAG) != null) {
            return;
        }
        new ResetPasswordSuccessDialogFragment()
                .show(getParentFragmentManager(), DIALOG_SUCCESS_TAG);
    }

    /** Tô xanh điều kiện đã đạt, để vòng tròn cho điều kiện chưa đạt. */
    private void renderRules(String password) {
        ivRuleLength.setImageResource(PasswordRules.hasMinLength(password)
                ? R.drawable.ic_rule_check
                : R.drawable.ic_rule_circle);
        ivRuleCase.setImageResource(PasswordRules.hasUpperAndLowerCase(password)
                ? R.drawable.ic_rule_check
                : R.drawable.ic_rule_circle);
        ivRuleDigit.setImageResource(PasswordRules.hasDigit(password)
                ? R.drawable.ic_rule_check
                : R.drawable.ic_rule_circle);
    }

    private void bindFieldFocus(View root, int containerId, EditText editText) {
        View container = root.findViewById(containerId);
        editText.setOnFocusChangeListener((v, hasFocus) -> container.setBackgroundResource(
                hasFocus ? R.drawable.bg_input_field_focused : R.drawable.bg_input_field));
    }

    /** Bàn phím ảo che ô nhập: đẩy nội dung cuộn lên phần bị che. */
    private void applyImeInsets(View root) {
        View scrollView = root.findViewById(R.id.scroll_change_password);
        ViewCompat.setOnApplyWindowInsetsListener(scrollView, (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            // Root của MainActivity đã trừ inset đáy của thanh hệ thống.
            int bottom = Math.max(0, ime.bottom - systemBars.bottom);
            view.setPadding(0, 0, 0, bottom);
            return insets;
        });
    }

    private String getText(EditText editText) {
        return editText.getText() != null ? editText.getText().toString() : "";
    }

    private void showMessage(@StringRes int messageRes) {
        Toast.makeText(requireContext(), messageRes, Toast.LENGTH_SHORT).show();
    }

    /** Ẩn/hiện mật khẩu và trả về trạng thái mới. */
    private boolean togglePassword(EditText editText, ImageView toggleButton, boolean isVisible) {
        boolean newState = !isVisible;
        if (newState) {
            editText.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            toggleButton.setImageResource(R.drawable.ic_eye);
        } else {
            editText.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            toggleButton.setImageResource(R.drawable.ic_eye_off);
        }
        editText.setSelection(editText.getText().length());
        return newState;
    }
}
