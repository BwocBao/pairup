package com.example.pairup.auth.forgot;

import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import android.widget.Button;
import com.example.pairup.R;

/**
 * Bước 1 của luồng quên mật khẩu: nhập email đã đăng ký.
 * Nút Back nằm ở {@link ForgotPasswordActivity}.
 */
public class ForgotPasswordEmailFragment extends Fragment {

    private EditText etEmail;
    private Button btnSendCode;
    private ForgotPasswordViewModel viewModel;

    public ForgotPasswordEmailFragment() {
        super(R.layout.fragment_forgot_email);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        etEmail = view.findViewById(R.id.etForgotEmail);
        btnSendCode = view.findViewById(R.id.btnSendCode);
        viewModel = new ViewModelProvider(requireActivity()).get(ForgotPasswordViewModel.class);

        btnSendCode.setOnClickListener(v -> sendCode());
        view.findViewById(R.id.tvBackToLogin).setOnClickListener(v -> requireActivity().finish());

        viewModel.getSendBusy().observe(getViewLifecycleOwner(), busy -> {
            boolean running = Boolean.TRUE.equals(busy);
            btnSendCode.setEnabled(!running);
            btnSendCode.setText(running ? R.string.forgot_sending : R.string.forgot_send_code);
        });

        viewModel.getSendSuccess().observe(getViewLifecycleOwner(), event -> {
            if (event.getContentIfNotHandled() == null) {
                return;
            }
            ((ForgotPasswordActivity) requireActivity()).submitEmail(viewModel.getEmail());
        });

        viewModel.getSendError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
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

        viewModel.sendCode(email);
    }
}
