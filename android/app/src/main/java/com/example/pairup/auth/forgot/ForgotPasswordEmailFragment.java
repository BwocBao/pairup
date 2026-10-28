package com.example.pairup.auth.forgot;

import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.example.pairup.R;

/**
 * Bước 1 của luồng quên mật khẩu: nhập email đã đăng ký.
 * Nút Back nằm ở {@link ForgotPasswordActivity}.
 */
public class ForgotPasswordEmailFragment extends Fragment {

    private EditText etEmail;

    public ForgotPasswordEmailFragment() {
        super(R.layout.fragment_forgot_email);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        etEmail = view.findViewById(R.id.etForgotEmail);

        view.findViewById(R.id.btnSendCode).setOnClickListener(v -> sendCode());
        view.findViewById(R.id.tvBackToLogin).setOnClickListener(v -> requireActivity().finish());
    }

    private void sendCode() {
        String email = etEmail.getText() != null
                ? etEmail.getText().toString().trim()
                : "";

        if (email.isEmpty()) {
            Toast.makeText(requireContext(), R.string.forgot_email_required, Toast.LENGTH_SHORT).show();
            etEmail.requestFocus();
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(requireContext(), R.string.forgot_email_invalid, Toast.LENGTH_SHORT).show();
            etEmail.requestFocus();
            return;
        }

        // TODO: gọi API gửi mã xác nhận về email khi có backend.
        ((ForgotPasswordActivity) requireActivity()).submitEmail(email);
    }
}
