package com.example.pairup.auth.login;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Patterns;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.lifecycle.ViewModelProvider;
import com.example.pairup.R;
import com.example.pairup.auth.forgot.ForgotPasswordActivity;
import com.example.pairup.auth.register.RegisterActivity;
import com.example.pairup.core.BaseActivity;
import com.example.pairup.main.MainActivity;

/**
 * Màn Đăng nhập: nhập email + mật khẩu, gọi {@link LoginViewModel}. Đăng nhập được thì mở màn chính (token đã được lưu trong
 * AuthRepository); sai thông tin hoặc lỗi mạng thì báo bằng Toast và ở lại màn này.
 */
public class LoginActivity extends BaseActivity {

    private LoginViewModel viewModel;

    private EditText etUsername;
    private EditText etPassword;
    private ImageView btnTogglePassword;
    private Button btnLogin;
    private Button btnRegister;
    private TextView tvForgotPassword;

    private boolean isPasswordVisible = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

        setContentView(R.layout.activity_login);

        viewModel = new ViewModelProvider(this).get(LoginViewModel.class);

        initViews();
        setupListeners();
        observeLogin();
    }

    private void initViews() {
        etUsername = findViewById(R.id.etUsername);
        etPassword = findViewById(R.id.etPassword);
        btnTogglePassword = findViewById(R.id.btnTogglePassword);
        btnLogin = findViewById(R.id.btnLogin);
        btnRegister = findViewById(R.id.btnRegister);
        tvForgotPassword = findViewById(R.id.tvForgotPassword);
    }

    private void setupListeners() {
        TextWatcher textWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateLoginButtonState();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };

        etUsername.addTextChangedListener(textWatcher);
        etPassword.addTextChangedListener(textWatcher);

        btnTogglePassword.setOnClickListener(v -> togglePasswordVisibility());

        btnLogin.setOnClickListener(v -> attemptLogin());
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE && btnLogin.isEnabled()) {
                attemptLogin();
                return true;
            }
            return false;
        });

        tvForgotPassword.setOnClickListener(v -> {
            Intent intent = new Intent(LoginActivity.this, ForgotPasswordActivity.class);
            startActivity(intent);
        });

        btnRegister.setOnClickListener(v -> {
            Intent intent = new Intent(LoginActivity.this, RegisterActivity.class);
            startActivity(intent);
        });
    }

    /** Kiểm tra sơ bộ rồi gửi lên server. Email cắt khoảng trắng hai đầu; mật khẩu giữ nguyên (khoảng trắng có thể là một phần mật khẩu). */
    private void attemptLogin() {
        String email = etUsername.getText().toString().trim();
        String password = etPassword.getText().toString();

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, R.string.forgot_email_invalid, Toast.LENGTH_SHORT).show();
            etUsername.requestFocus();
            return;
        }
        hideKeyboard(etPassword);
        viewModel.login(email, password);
    }

    /**
     * Quan sát kết quả từ LoginViewModel. Thành công thì mở màn chính rồi {@code finish()} để nút Back không quay lại màn đăng nhập. Sự kiện bọc trong {@code Event} và chỉ
     * lấy một lần ({@code getContentIfNotHandled}) để xoay màn hình không hiện lại toast hay mở lại màn chính.
     */
    private void observeLogin() {
        viewModel.getBusy().observe(this, busy -> {
            boolean running = Boolean.TRUE.equals(busy);
            btnLogin.setText(running ? R.string.login_button_loading : R.string.login_button);
            updateLoginButtonState();
        });

        viewModel.getSuccess().observe(this, event -> {
            if (event.getContentIfNotHandled() == null) {
                return;
            }
            startActivity(new Intent(LoginActivity.this, MainActivity.class));
            finish();
        });

        viewModel.getError().observe(this, event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            }
        });

        viewModel.getEmailNotVerified().observe(this, event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Nút Đăng nhập chỉ bấm được khi đã nhập đủ hai ô và không đang gửi yêu cầu. */
    private void updateLoginButtonState() {
        String username = etUsername.getText().toString().trim();
        String password = etPassword.getText().toString();
        boolean busy = Boolean.TRUE.equals(viewModel.getBusy().getValue());
        boolean isValid = !username.isEmpty() && !password.isEmpty() && !busy;

        btnLogin.setEnabled(isValid);
        btnLogin.setAlpha(isValid || busy ? 1.0f : 0.4f);
    }

    private void togglePasswordVisibility() {
        isPasswordVisible = !isPasswordVisible;

        if (isPasswordVisible) {
            etPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            btnTogglePassword.setImageResource(R.drawable.ic_eye);
        } else {
            etPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            btnTogglePassword.setImageResource(R.drawable.ic_eye_off);
        }

        etPassword.setSelection(etPassword.getText().length());
    }
}
