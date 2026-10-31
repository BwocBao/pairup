package com.example.pairup.auth.forgot;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.example.pairup.R;
import android.widget.Button;

/**
 * Bước 3 của luồng quên mật khẩu: đặt mật khẩu mới.
 *
 * <p>3 điều kiện (độ dài, chữ hoa/thường, chữ số) được cập nhật ngay khi người dùng nhập.
 * Khi hợp lệ, {@link ResetPasswordSuccessDialogFragment} sẽ hiển thị xác nhận.</p>
 */
public class ForgotPasswordResetFragment extends Fragment {

    private static final int MIN_PASSWORD_LENGTH = 8;

    private EditText etNewPassword;
    private EditText etConfirmPassword;
    private Button btnReset;
    private ForgotPasswordViewModel viewModel;
    private ImageView ivRuleLength;
    private ImageView ivRuleCase;
    private ImageView ivRuleDigit;

    private boolean isNewPasswordVisible = false;
    private boolean isConfirmPasswordVisible = false;

    public ForgotPasswordResetFragment() {
        super(R.layout.fragment_forgot_reset);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        etNewPassword = view.findViewById(R.id.etNewPassword);
        etConfirmPassword = view.findViewById(R.id.etConfirmNewPassword);
        ivRuleLength = view.findViewById(R.id.ivRuleLength);
        ivRuleCase = view.findViewById(R.id.ivRuleCase);
        ivRuleDigit = view.findViewById(R.id.ivRuleDigit);

        ImageView btnToggleNewPassword = view.findViewById(R.id.btnToggleNewPassword);
        ImageView btnToggleConfirmPassword = view.findViewById(R.id.btnToggleConfirmPassword);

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

        btnReset = view.findViewById(R.id.btnResetPassword);
        viewModel = ((ForgotPasswordActivity) requireActivity()).getViewModel();
        btnReset.setOnClickListener(v -> resetPassword());
        observeViewModel();

        renderRules(getPassword());
    }

    private void observeViewModel() {
        viewModel.getResetBusy().observe(getViewLifecycleOwner(), busy -> {
            boolean running = Boolean.TRUE.equals(busy);
            btnReset.setEnabled(!running);
            btnReset.setText(running ? R.string.forgot_resetting : R.string.forgot_reset_button);
        });

        viewModel.getResetSuccess().observe(getViewLifecycleOwner(), event -> {
            if (event.getContentIfNotHandled() != null) {
                ((ForgotPasswordActivity) requireActivity()).showResetSuccessDialog();
            }
        });

        viewModel.getResetError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });

        // Phiên đặt lại hết hạn (quá 10 phút hoặc đã dùng): không thử lại được, quay về bước 1 xin mã mới.
        viewModel.getResetExpired().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                ((ForgotPasswordActivity) requireActivity()).backToEmailStep();
            }
        });
    }

    private void resetPassword() {
        String password = getPassword();
        String confirmPassword = etConfirmPassword.getText() != null
                ? etConfirmPassword.getText().toString()
                : "";

        if (password.isEmpty()) {
            Toast.makeText(requireContext(), R.string.forgot_password_required, Toast.LENGTH_SHORT).show();
            etNewPassword.requestFocus();
            return;
        }

        if (!meetsAllRules(password)) {
            Toast.makeText(requireContext(), R.string.forgot_password_weak, Toast.LENGTH_SHORT).show();
            etNewPassword.requestFocus();
            return;
        }

        if (!password.equals(confirmPassword)) {
            Toast.makeText(requireContext(), R.string.forgot_password_mismatch, Toast.LENGTH_SHORT).show();
            etConfirmPassword.requestFocus();
            return;
        }

        viewModel.resetPassword(password);
    }

    private String getPassword() {
        return etNewPassword.getText() != null
                ? etNewPassword.getText().toString()
                : "";
    }

    /** Tô xanh các điều kiện đã đạt, để vòng tròn xám cho điều kiện chưa đạt. */
    private void renderRules(String password) {
        ivRuleLength.setImageResource(hasMinLength(password)
                ? R.drawable.ic_rule_check
                : R.drawable.ic_rule_circle);
        ivRuleCase.setImageResource(hasUpperAndLowerCase(password)
                ? R.drawable.ic_rule_check
                : R.drawable.ic_rule_circle);
        ivRuleDigit.setImageResource(hasDigit(password)
                ? R.drawable.ic_rule_check
                : R.drawable.ic_rule_circle);
    }

    private boolean meetsAllRules(String password) {
        return hasMinLength(password) && hasUpperAndLowerCase(password) && hasDigit(password);
    }

    private boolean hasMinLength(String password) {
        return password.length() >= MIN_PASSWORD_LENGTH;
    }

    private boolean hasUpperAndLowerCase(String password) {
        boolean hasUpper = false;
        boolean hasLower = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            }
            if (hasUpper && hasLower) {
                return true;
            }
        }
        return false;
    }

    private boolean hasDigit(String password) {
        for (int i = 0; i < password.length(); i++) {
            if (Character.isDigit(password.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ẩn/hiện mật khẩu và trả về trạng thái mới.
     */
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
