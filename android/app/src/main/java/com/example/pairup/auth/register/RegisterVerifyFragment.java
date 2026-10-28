package com.example.pairup.auth.register;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;


import com.example.pairup.R;
import com.example.pairup.core.EmailMask;
import java.util.Locale;

/**
 * Bước 4 của luồng đăng ký: xác nhận email đã dùng để đăng ký.
 *
 * <p>Tài khoản đã được tạo ở bước 3 (server gửi mã 6 số, sống 10 phút). Nhập đúng mã thì
 * server trả token, app lưu phiên và mở màn hình hoàn tất. Bộ đếm "Gửi lại mã sau: mm:ss"
 * chạy theo {@code resendAfterSeconds} của server; "Nhập lại" quay về bước 1 để sửa email.</p>
 */
public class RegisterVerifyFragment extends Fragment {

    private static final int CODE_LENGTH = 6;
    private static final long COUNTDOWN_INTERVAL_MS = 1_000L;

    private static final int[] CODE_BOX_IDS = new int[]{
            R.id.etCode1,
            R.id.etCode2,
            R.id.etCode3,
            R.id.etCode4,
            R.id.etCode5,
            R.id.etCode6
    };

    private final EditText[] codeInputs = new EditText[CODE_LENGTH];

    private TextView tvSubtitle;
    private TextView tvResendCode;
    private Button btnConfirm;
    private CountDownTimer resendTimer;
    private String email = "";
    private RegisterViewModel viewModel;

    public RegisterVerifyFragment() {
        super(R.layout.fragment_register_verify);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RegisterActivity activity = (RegisterActivity) requireActivity();
        viewModel = activity.getViewModel();

        tvSubtitle = view.findViewById(R.id.tvVerifySubtitle);
        tvResendCode = view.findViewById(R.id.tvResendCode);
        btnConfirm = view.findViewById(R.id.btnConfirmVerify);

        bindCodeBoxes(view);

        if (email.isEmpty()) {
            email = viewModel.getEmail();
        }
        renderSubtitle();

        btnConfirm.setOnClickListener(v -> confirmCode());
        view.findViewById(R.id.tvEnterAgain).setOnClickListener(v -> activity.backToAccountStep());

        tvResendCode.setOnClickListener(v -> resendCode());
        observeVerification();

        startResendCountdown(viewModel.getResendAfterSeconds());
    }

    @Override
    public void onDestroyView() {
        cancelCountdown();
        super.onDestroyView();
    }

    /** Activity gọi khi đăng ký lại (có thể đổi email): xoá mã cũ, đếm lại từ đầu. */
    public void resetForEmail(String email) {
        this.email = email != null ? email : "";

        if (getView() == null) {
            return;
        }
        clearCodeInputs();
        renderSubtitle();
        startResendCountdown(viewModel.getResendAfterSeconds());
    }

    private void observeVerification() {
        viewModel.getVerifyBusy().observe(getViewLifecycleOwner(), busy -> {
            boolean running = Boolean.TRUE.equals(busy);
            btnConfirm.setEnabled(!running);
            btnConfirm.setText(running
                    ? R.string.register_verify_confirming
                    : R.string.register_verify_confirm);
        });

        viewModel.getVerifySuccess().observe(getViewLifecycleOwner(), event -> {
            if (event.getContentIfNotHandled() == null) {
                return;
            }
            ((RegisterActivity) requireActivity()).completeRegistration();
        });

        viewModel.getVerifyError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });

        viewModel.getResendSuccess().observe(getViewLifecycleOwner(), event -> {
            Long seconds = event.getContentIfNotHandled();
            if (seconds == null) {
                return;
            }
            Toast.makeText(requireContext(), R.string.register_verify_resent, Toast.LENGTH_SHORT).show();
            clearCodeInputs();
            startResendCountdown(seconds);
        });

        viewModel.getResendError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message == null) {
                return;
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            showResendReady();
        });
    }

    private void bindCodeBoxes(View view) {
        for (int i = 0; i < CODE_LENGTH; i++) {
            final int index = i;
            EditText input = view.findViewById(CODE_BOX_IDS[i]);
            codeInputs[i] = input;

            input.setOnFocusChangeListener((v, hasFocus) -> {
                input.setBackgroundResource(hasFocus
                        ? R.drawable.bg_code_box_focused
                        : R.drawable.bg_code_box);
                if (hasFocus) {
                    input.selectAll();
                }
            });

            // Gõ xong 1 số thì nhảy sang ô kế tiếp.
            input.addTextChangedListener(new SimpleTextWatcher() {
                @Override
                public void afterTextChanged(android.text.Editable s) {
                    if (s.length() == 1 && index < CODE_LENGTH - 1) {
                        codeInputs[index + 1].requestFocus();
                    }
                }
            });

            // Xoá ở ô rỗng thì lùi về ô trước.
            input.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DEL) {
                    EditText editText = (EditText) v;
                    if (editText.getText().length() == 0 && index > 0) {
                        codeInputs[index - 1].requestFocus();
                        codeInputs[index - 1].setText("");
                        return true;
                    }
                }
                return false;
            });
        }
    }

    private void confirmCode() {
        if (!isCodeComplete()) {
            Toast.makeText(requireContext(), R.string.register_verify_incomplete, Toast.LENGTH_SHORT).show();
            return;
        }
        viewModel.verifyEmail(getCode());
    }

    private String getCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (EditText input : codeInputs) {
            code.append(input.getText());
        }
        return code.toString();
    }

    private boolean isCodeComplete() {
        for (EditText input : codeInputs) {
            if (input == null || input.getText().length() == 0) {
                return false;
            }
        }
        return true;
    }

    private void clearCodeInputs() {
        for (EditText input : codeInputs) {
            if (input != null) {
                input.setText("");
            }
        }
        if (codeInputs[0] != null) {
            codeInputs[0].requestFocus();
        }
    }

    private void renderSubtitle() {
        if (tvSubtitle == null) {
            return;
        }
        tvSubtitle.setText(getString(R.string.register_verify_subtitle, EmailMask.mask(email)));
    }

    private void resendCode() {
        if (tvResendCode == null || !tvResendCode.isClickable()) {
            return;
        }
        // Khoá nút ngay để tránh bấm liên tiếp; server cũng chặn 60 giây giữa hai lần gửi.
        tvResendCode.setClickable(false);
        viewModel.resendVerification();
    }

    private void startResendCountdown(long cooldownSeconds) {
        cancelCountdown();
        if (tvResendCode == null || cooldownSeconds <= 0) {
            showResendReady();
            return;
        }

        tvResendCode.setClickable(false);
        tvResendCode.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));
        renderResendRemaining(cooldownSeconds * 1000L);

        resendTimer = new CountDownTimer(cooldownSeconds * 1000L, COUNTDOWN_INTERVAL_MS) {
            @Override
            public void onTick(long millisUntilFinished) {
                if (tvResendCode == null || !isAdded()) {
                    return;
                }
                renderResendRemaining(millisUntilFinished);
            }

            @Override
            public void onFinish() {
                resendTimer = null;
                showResendReady();
            }
        }.start();
    }

    private void renderResendRemaining(long millisUntilFinished) {
        long totalSeconds = (millisUntilFinished + 999) / 1000;
        String time = String.format(
                Locale.getDefault(),
                "%02d:%02d",
                totalSeconds / 60,
                totalSeconds % 60
        );

        String text = getString(R.string.register_verify_resend_in, time);
        SpannableString spannable = new SpannableString(text);
        int timeStart = text.length() - time.length();
        spannable.setSpan(
                new ForegroundColorSpan(ContextCompat.getColor(
                        requireContext(), R.color.forgot_resend_time)),
                timeStart,
                text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );
        tvResendCode.setText(spannable);
    }

    private void showResendReady() {
        if (tvResendCode == null || !isAdded()) {
            return;
        }
        tvResendCode.setText(R.string.register_verify_resend);
        tvResendCode.setTextColor(ContextCompat.getColor(
                requireContext(), R.color.forgot_resend_time));
        tvResendCode.setClickable(true);
    }

    private void cancelCountdown() {
        if (resendTimer != null) {
            resendTimer.cancel();
            resendTimer = null;
        }
    }

    /** TextWatcher rút gọn, chỉ cần afterTextChanged. */
    private abstract static class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }
}
