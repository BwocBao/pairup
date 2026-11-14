package com.example.pairup.auth.register;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatCheckBox;
import androidx.fragment.app.Fragment;

import com.example.pairup.R;
import com.example.pairup.auth.login.LoginActivity;
import com.example.pairup.core.PasswordRules;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Bước 1 của luồng đăng ký: nhập thông tin tài khoản.
 * Nút Back và thanh tiến trình nằm ở {@link RegisterActivity}.
 *
 * <p>Lỗi nhập liệu hiện bằng {@link TextInputLayout#setError(CharSequence)}: viền ô chuyển đỏ và câu nhắc nằm ngay dưới ô.
 * Không dùng {@code EditText.setError} vì bong bóng lỗi của nó đè lên nhãn ô bên dưới, còn icon cảnh báo thì chen vào chỗ
 * icon ẩn/hiện mật khẩu. Lỗi tự xoá khi người dùng sửa lại nội dung ô đó.</p>
 */
public class RegisterStep1Fragment extends Fragment {

    private TextInputLayout tilUsername;
    private TextInputLayout tilEmail;
    private TextInputLayout tilPassword;
    private TextInputLayout tilConfirmPassword;
    private TextInputEditText etUsername;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private TextInputEditText etConfirmPassword;
    private AppCompatCheckBox cbAgreeTerms;
    private Button btnNext;
    private TextView tvLogin;

    public RegisterStep1Fragment() {
        super(R.layout.fragment_register_step1);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        initViews(view);
        setupListeners();
    }

    private void initViews(View view) {
        tilUsername = view.findViewById(R.id.tilUsername);
        tilEmail = view.findViewById(R.id.tilEmail);
        tilPassword = view.findViewById(R.id.tilPassword);
        tilConfirmPassword = view.findViewById(R.id.tilConfirmPassword);
        etUsername = view.findViewById(R.id.etUsername);
        etEmail = view.findViewById(R.id.etEmail);
        etPassword = view.findViewById(R.id.etPassword);
        etConfirmPassword = view.findViewById(R.id.etConfirmPassword);
        cbAgreeTerms = view.findViewById(R.id.cbAgreeTerms);
        btnNext = view.findViewById(R.id.btnNext);
        tvLogin = view.findViewById(R.id.tvLogin);

        // Bỏ màu tint của theme cho ô tick: tint tô đè một màu lên cả nền hồng lẫn dấu tick trắng
        // nên nhìn chỉ thấy một ô đặc, mất dấu tick.
        cbAgreeTerms.setButtonTintList(null);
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

        // Sửa lại ô nào thì xoá lỗi của ô đó, viền trở về bình thường.
        clearErrorOnEdit(etUsername, tilUsername);
        clearErrorOnEdit(etEmail, tilEmail);
        clearErrorOnEdit(etPassword, tilPassword);
        clearErrorOnEdit(etConfirmPassword, tilConfirmPassword);
    }

    /** Gõ lại nội dung thì bỏ câu báo lỗi và viền đỏ của ô đó. */
    private void clearErrorOnEdit(TextInputEditText input, TextInputLayout field) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                field.setError(null);
            }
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
            return fail(tilUsername, etUsername, "Vui lòng nhập tên người dùng");
        }

        if (email.isEmpty()) {
            return fail(tilEmail, etEmail, "Vui lòng nhập email");
        }

        // Bước cuối gửi email xác nhận nên phải là email hợp lệ.
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return fail(tilEmail, etEmail, getString(R.string.register_email_invalid));
        }

        if (password.isEmpty()) {
            return fail(tilPassword, etPassword, "Vui lòng nhập mật khẩu");
        }

        // Cùng quy tắc với backend: 8-72 ký tự, có chữ hoa, chữ thường và số.
        if (!PasswordRules.meetsAll(password)) {
            return fail(tilPassword, etPassword, getString(R.string.register_password_rule));
        }
        if (password.length() > 72) {
            return fail(tilPassword, etPassword, getString(R.string.register_password_too_long));
        }

        if (confirmPassword.isEmpty()) {
            return fail(tilConfirmPassword, etConfirmPassword, "Vui lòng xác nhận mật khẩu");
        }

        if (!password.equals(confirmPassword)) {
            return fail(tilConfirmPassword, etConfirmPassword, "Mật khẩu nhập lại không khớp");
        }

        if (!cbAgreeTerms.isChecked()) {
            Toast.makeText(requireContext(), "Bạn cần đồng ý với Điều khoản để tiếp tục", Toast.LENGTH_SHORT).show();
            return false;
        }

        return true;
    }

    /** Hiện lỗi dưới ô nhập (viền đỏ + câu nhắc) rồi đưa con trỏ vào ô đó. Luôn trả false để gọi cho gọn. */
    private boolean fail(TextInputLayout field, View input, String message) {
        field.setError(message);
        input.requestFocus();
        return false;
    }
}
