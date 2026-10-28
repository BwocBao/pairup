package com.example.pairup.auth.register;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.pairup.R;
import com.example.pairup.auth.login.LoginActivity;
import com.example.pairup.core.PasswordRules;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Bước 1 của luồng đăng ký: nhập thông tin tài khoản.
 * Nút Back và thanh tiến trình nằm ở {@link RegisterActivity}.
 */
public class RegisterStep1Fragment extends Fragment {

    private TextInputEditText etUsername;
    private TextInputEditText etEmail;
    private MaterialAutoCompleteTextView actvLanguage;
    private TextInputEditText etPassword;
    private TextInputEditText etConfirmPassword;
    private MaterialCheckBox cbAgreeTerms;
    private Button btnNext;
    private TextView tvLogin;

    public RegisterStep1Fragment() {
        super(R.layout.fragment_register_step1);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        initViews(view);
        setupLanguageDropdown();
        setupListeners();
    }

    private void initViews(View view) {
        etUsername = view.findViewById(R.id.etUsername);
        etEmail = view.findViewById(R.id.etEmail);
        actvLanguage = view.findViewById(R.id.actvLanguage);
        etPassword = view.findViewById(R.id.etPassword);
        etConfirmPassword = view.findViewById(R.id.etConfirmPassword);
        cbAgreeTerms = view.findViewById(R.id.cbAgreeTerms);
        btnNext = view.findViewById(R.id.btnNext);
        tvLogin = view.findViewById(R.id.tvLogin);
    }

    private void setupLanguageDropdown() {
        String[] languages = new String[]{"Tiếng Việt", "English", "日本語", "한국어", "中文"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                languages
        );
        actvLanguage.setAdapter(adapter);
    }

    private void setupListeners() {
        // Nút Tiếp tục: kiểm tra dữ liệu rồi sang bước chọn trình độ.
        btnNext.setOnClickListener(v -> {
            if (validateInputs()) {
                RegisterActivity activity = (RegisterActivity) requireActivity();
                activity.getViewModel().saveAccount(getUsername(), getEmail(), getPassword());
                activity.goToLevelStep();
            }
        });

        // Link Đăng nhập
        tvLogin.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            requireActivity().finish();
        });
    }

    private String getUsername() {
        return etUsername.getText() != null ? etUsername.getText().toString().trim() : "";
    }

    private String getEmail() {
        return etEmail.getText() != null ? etEmail.getText().toString().trim() : "";
    }

    /** Không trim: khoảng trắng có thể là một phần của mật khẩu người dùng đặt. */
    private String getPassword() {
        return etPassword.getText() != null ? etPassword.getText().toString() : "";
    }

    private boolean validateInputs() {
        String username = getUsername();
        String email = getEmail();
        String password = getPassword();
        String confirmPassword = etConfirmPassword.getText() != null
                ? etConfirmPassword.getText().toString()
                : "";

        if (username.isEmpty()) {
            etUsername.setError("Vui lòng nhập tên người dùng");
            etUsername.requestFocus();
            return false;
        }

        if (email.isEmpty()) {
            etEmail.setError("Vui lòng nhập email");
            etEmail.requestFocus();
            return false;
        }

        // Bước cuối gửi email xác nhận nên phải là email hợp lệ.
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.setError(getString(R.string.register_email_invalid));
            etEmail.requestFocus();
            return false;
        }

        if (password.isEmpty()) {
            etPassword.setError("Vui lòng nhập mật khẩu");
            etPassword.requestFocus();
            return false;
        }

        // Cùng quy tắc với backend: 8-72 ký tự, có chữ hoa, chữ thường và số.
        if (!PasswordRules.meetsAll(password)) {
            etPassword.setError(getString(R.string.register_password_rule));
            etPassword.requestFocus();
            return false;
        }
        if (password.length() > 72) {
            etPassword.setError(getString(R.string.register_password_too_long));
            etPassword.requestFocus();
            return false;
        }

        if (confirmPassword.isEmpty()) {
            etConfirmPassword.setError("Vui lòng xác nhận mật khẩu");
            etConfirmPassword.requestFocus();
            return false;
        }

        if (!password.equals(confirmPassword)) {
            etConfirmPassword.setError("Mật khẩu nhập lại không khớp");
            etConfirmPassword.requestFocus();
            return false;
        }

        if (!cbAgreeTerms.isChecked()) {
            Toast.makeText(requireContext(), "Bạn cần đồng ý với Điều khoản để tiếp tục", Toast.LENGTH_SHORT).show();
            return false;
        }

        return true;
    }
}
