package com.example.pairup;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import java.util.Locale;

/**
 * Bước 2 (mới) của luồng đăng ký: xác nhận email đã nhập ở bước 1.
 *
 * <p>Người dùng nhập mã 6 số đã gửi tới email. Chỉ khi mã được xác nhận mới sang được
 * các bước chọn trình độ / mục tiêu. Có bộ đếm ngược "Gửi lại mã sau: mm:ss";
 * "Nhập lại" quay về bước 1 để sửa email.</p>
 *
 * <p>Dựng theo {@link ForgotPasswordCodeFragment} nhưng dùng khung của luồng đăng ký.
 * Chưa có backend nên mã nào đủ 6 số cũng được chấp nhận (xem TODO trong {@link #confirmCode()}).</p>
 */
public class RegisterVerifyFragment extends Fragment {

    private static final int CODE_LENGTH = 6;
    private static final long RESEND_COOLDOWN_MS = 45_000L;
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
    private CountDownTimer resendTimer;
    private String email = "";

    public RegisterVerifyFragment() {
        super(R.layout.fragment_register_verify);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvSubtitle = view.findViewById(R.id.tvVerifySubtitle);
        tvResendCode = view.findViewById(R.id.tvResendCode);

        bindCodeBoxes(view);

        RegisterActivity activity = (RegisterActivity) requireActivity();
        if (email.isEmpty()) {
            email = activity.getEmail();
        }
        renderSubtitle();

        view.findViewById(R.id.btnConfirmVerify).setOnClickListener(v -> confirmCode());
        view.findViewById(R.id.tvEnterAgain).setOnClickListener(v -> activity.backToAccountStep());

        tvResendCode.setOnClickListener(v -> resendCode());
        startResendCountdown();
    }

    @Override
    public void onDestroyView() {
        cancelCountdown();
        super.onDestroyView();
    }

    /** Activity gọi khi người dùng quay lại bước 1 và đổi email: xoá mã cũ, đếm lại từ đầu. */
    public void resetForEmail(String email) {
        this.email = email != null ? email : "";

        if (getView() == null) {
            return;
        }
        clearCodeInputs();
        renderSubtitle();
        startResendCountdown();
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

        // TODO: kiểm tra mã xác nhận với server khi có API; hiện tại chấp nhận mã đủ 6 số.
        RegisterActivity activity = (RegisterActivity) requireActivity();
        activity.goToNextStep();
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
        if (tvResendCode == null) {
            return;
        }
        // TODO: gọi API gửi lại mã xác nhận khi có backend.
        Toast.makeText(requireContext(), R.string.register_verify_resent, Toast.LENGTH_SHORT).show();
        clearCodeInputs();
        startResendCountdown();
    }

    private void startResendCountdown() {
        cancelCountdown();
        if (tvResendCode == null) {
            return;
        }

        tvResendCode.setClickable(false);
        tvResendCode.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));

        resendTimer = new CountDownTimer(RESEND_COOLDOWN_MS, COUNTDOWN_INTERVAL_MS) {
            @Override
            public void onTick(long millisUntilFinished) {
                if (tvResendCode == null || !isAdded()) {
                    return;
                }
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

            @Override
            public void onFinish() {
                if (tvResendCode == null || !isAdded()) {
                    return;
                }
                tvResendCode.setText(R.string.register_verify_resend);
                tvResendCode.setTextColor(ContextCompat.getColor(
                        requireContext(), R.color.forgot_resend_time));
                tvResendCode.setClickable(true);
            }
        }.start();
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
