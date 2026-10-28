package com.example.pairup.call;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;

import java.io.IOException;
import java.util.Locale;

/**
 * Màn gọi video - Figma 349:1495 (Mời luyện lại), 349:1531 (Không nhận cuộc gọi)
 * và 403:3104 (Vào phòng nói chuyện).
 *
 * <p>Một fragment gồm ba trạng thái:</p>
 * <ul>
 *   <li>{@code OUTGOING}: đang mời người kia, đếm ngược 60 giây.</li>
 *   <li>{@code CONNECTED}: đã vào phòng, hai khung video + đồng hồ đếm lên.</li>
 *   <li>{@code TIMEOUT}: người kia không nhận, hiện "chưa thể nhận lúc này".</li>
 * </ul>
 *
 * <p>Hiện chưa có backend nên cuộc gọi tự nhận sau 5 giây (TODO: thay bằng sự
 * kiện cuộc gọi thật). Trạng thái hết hạn đã dựng sẵn nhưng trên máy sẽ không
 * xảy ra vì luôn được nhận trước khi hết 60 giây. Nền là GIF mờ 50% kèm hiệu
 * ứng Ken Burns; micro/camera chỉ đổi độ mờ (TODO: gắn API thiết bị).</p>
 */
public class CallFragment extends Fragment {

    public static final String ARG_NAME = "conversationName";
    public static final String ARG_AVATAR_RES = "avatarRes";
    public static final String ARG_AVATAR_LETTER = "avatarLetter";

    private static final String DEFAULT_NAME = "Hana";
    private static final long INVITE_DURATION_MS = 60_000L;
    private static final long AUTO_ACCEPT_DELAY_MS = 5_000L;
    private static final long ROOM_TICK_MS = 1_000L;

    private static final String STATE_PHASE = "callPhase";
    private static final String STATE_COUNTDOWN = "countdownSeconds";
    private static final String STATE_ELAPSED = "elapsedSeconds";

    private enum Phase {
        OUTGOING,
        CONNECTED,
        TIMEOUT
    }

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable autoAccept = this::connect;
    private final Runnable roomTick = new Runnable() {
        @Override
        public void run() {
            elapsedSeconds++;
            updateRoomTimer();
            handler.postDelayed(this, ROOM_TICK_MS);
        }
    };

    private Phase phase = Phase.OUTGOING;
    private int countdownSeconds = (int) (INVITE_DURATION_MS / 1000);
    private int elapsedSeconds;
    private boolean micOn = true;
    private boolean cameraOn = true;

    private String conversationName = DEFAULT_NAME;

    private CountDownTimer countdownTimer;
    private AnimatedImageDrawable animatedBackdrop;
    private AnimatorSet kenBurns;

    public CallFragment() {
        super(R.layout.fragment_call);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        conversationName = args != null ? args.getString(ARG_NAME, DEFAULT_NAME) : DEFAULT_NAME;
        int avatarRes = args != null ? args.getInt(ARG_AVATAR_RES, 0) : 0;
        String avatarLetter = args != null ? args.getString(ARG_AVATAR_LETTER) : null;

        ((TextView) view.findViewById(R.id.tv_call_remote_name)).setText(conversationName);
        ((TextView) view.findViewById(R.id.tv_call_inviting))
                .setText(getString(R.string.call_inviting, conversationName));
        ChatAvatar.bind(view, avatarRes, avatarLetter);

        bindActions(view);
        setupBackdrop(view);

        if (savedInstanceState != null) {
            phase = Phase.valueOf(savedInstanceState.getString(STATE_PHASE, Phase.OUTGOING.name()));
            countdownSeconds = savedInstanceState.getInt(STATE_COUNTDOWN, countdownSeconds);
            elapsedSeconds = savedInstanceState.getInt(STATE_ELAPSED, 0);
        }

        applyPhase();

        // Màn gọi cần sáng trong suốt cuộc gọi.
        requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_PHASE, phase.name());
        outState.putInt(STATE_COUNTDOWN, countdownSeconds);
        outState.putInt(STATE_ELAPSED, elapsedSeconds);
    }

    @Override
    public void onDestroyView() {
        cancelCountdown();
        handler.removeCallbacksAndMessages(null);
        stopBackdropAnimation();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedBackdrop != null) {
            animatedBackdrop.stop();
            animatedBackdrop = null;
        }
        Activity activity = getActivity();
        if (activity != null) {
            activity.getWindow()
                    .clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        super.onDestroyView();
    }

    private void bindActions(@NonNull View view) {
        view.findViewById(R.id.btn_call_close).setOnClickListener(v -> navigateUp());
        view.findViewById(R.id.btn_call_cancel).setOnClickListener(v -> navigateUp());
        view.findViewById(R.id.btn_call_end).setOnClickListener(v -> navigateUp());

        // TODO: mở đoạn chat nổi trong lúc gọi khi có backend.
        view.findViewById(R.id.btn_call_chat).setOnClickListener(v -> navigateUp());

        // TODO: bật/tắt micro thật qua API thiết bị; hiện chỉ đổi độ mờ.
        view.findViewById(R.id.btn_call_mic).setOnClickListener(v -> {
            micOn = !micOn;
            v.setAlpha(micOn ? 1f : 0.4f);
        });

        // TODO: bật/tắt camera thật qua API thiết bị; hiện chỉ đổi độ mờ.
        view.findViewById(R.id.btn_call_camera).setOnClickListener(v -> {
            cameraOn = !cameraOn;
            v.setAlpha(cameraOn ? 1f : 0.4f);
        });

        // TODO: mở bảng tùy chọn cuộc gọi (loa, chia sẻ màn hình...) khi có backend.
        view.findViewById(R.id.btn_call_more).setOnClickListener(v -> {
        });
    }

    private void navigateUp() {
        NavHostFragment.findNavController(this).navigateUp();
    }

    /** Nền GIF (API 28+) hoặc khung hình đầu (API 26-27) + Ken Burns chạy chậm. */
    private void setupBackdrop(@NonNull View view) {
        ImageView backdrop = view.findViewById(R.id.iv_call_backdrop);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(
                        requireContext().getResources(), R.drawable.img_call_backdrop);
                Drawable drawable = ImageDecoder.decodeDrawable(source);
                if (drawable instanceof AnimatedImageDrawable) {
                    animatedBackdrop = (AnimatedImageDrawable) drawable;
                    animatedBackdrop.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    backdrop.setImageDrawable(animatedBackdrop);
                    animatedBackdrop.start();
                } else {
                    backdrop.setImageDrawable(drawable);
                }
            } catch (IOException e) {
                backdrop.setImageResource(R.drawable.img_call_backdrop);
            }
        } else {
            backdrop.setImageResource(R.drawable.img_call_backdrop);
        }

        startKenBurns(backdrop);
    }

    private void startKenBurns(@NonNull ImageView backdrop) {
        ObjectAnimator zoomX = ObjectAnimator.ofFloat(backdrop, View.SCALE_X, 1f, 1.12f);
        ObjectAnimator zoomY = ObjectAnimator.ofFloat(backdrop, View.SCALE_Y, 1f, 1.12f);
        ObjectAnimator panX = ObjectAnimator.ofFloat(backdrop, View.TRANSLATION_X, -12f, 12f);
        ObjectAnimator panY = ObjectAnimator.ofFloat(backdrop, View.TRANSLATION_Y, 8f, -8f);

        ObjectAnimator[] animators = {zoomX, zoomY, panX, panY};
        for (ObjectAnimator animator : animators) {
            animator.setDuration(14_000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.REVERSE);
            animator.setInterpolator(new LinearInterpolator());
        }

        kenBurns = new AnimatorSet();
        kenBurns.playTogether(animators);
        kenBurns.start();
    }

    private void stopBackdropAnimation() {
        if (kenBurns != null) {
            kenBurns.cancel();
            kenBurns = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedBackdrop != null) {
            animatedBackdrop.stop();
        }
    }

    private void applyPhase() {
        switch (phase) {
            case CONNECTED:
                applyConnectedState();
                break;
            case TIMEOUT:
                applyTimeoutState();
                break;
            case OUTGOING:
            default:
                applyWaitingState();
                break;
        }
    }

    /** Đang mời: đếm ngược 60 giây và hẹn tự nhận sau 5 giây (mock). */
    private void applyWaitingState() {
        View view = getView();
        if (view == null) {
            return;
        }
        view.findViewById(R.id.layout_call_waiting).setVisibility(View.VISIBLE);
        view.findViewById(R.id.layout_call_room).setVisibility(View.GONE);

        ((TextView) view.findViewById(R.id.tv_call_waiting_title))
                .setText(R.string.call_title);
        ((TextView) view.findViewById(R.id.tv_call_countdown))
                .setText(getString(R.string.call_countdown, countdownSeconds));
        ((TextView) view.findViewById(R.id.tv_call_inviting))
                .setText(getString(R.string.call_inviting, conversationName));
        view.findViewById(R.id.tv_call_expiry).setVisibility(View.VISIBLE);
        ((TextView) view.findViewById(R.id.btn_call_cancel))
                .setText(R.string.call_cancel_invite);

        startCountdown();
        handler.postDelayed(autoAccept, AUTO_ACCEPT_DELAY_MS);
    }

    private void startCountdown() {
        cancelCountdown();
        countdownTimer = new CountDownTimer(countdownSeconds * 1000L, 1_000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                countdownSeconds = (int) (millisUntilFinished / 1000L);
                updateCountdown();
            }

            @Override
            public void onFinish() {
                countdownSeconds = 0;
                updateCountdown();
                showTimeout();
            }
        };
        countdownTimer.start();
    }

    private void updateCountdown() {
        View view = getView();
        if (view != null) {
            ((TextView) view.findViewById(R.id.tv_call_countdown))
                    .setText(getString(R.string.call_countdown, countdownSeconds));
        }
    }

    private void cancelCountdown() {
        if (countdownTimer != null) {
            countdownTimer.cancel();
            countdownTimer = null;
        }
    }

    /** Người kia không nhận sau 60 giây - Figma 349:1531. */
    private void showTimeout() {
        if (phase != Phase.OUTGOING) {
            return;
        }
        phase = Phase.TIMEOUT;
        cancelCountdown();
        handler.removeCallbacks(autoAccept);
        applyTimeoutState();
    }

    private void applyTimeoutState() {
        View view = getView();
        if (view == null) {
            return;
        }
        view.findViewById(R.id.layout_call_waiting).setVisibility(View.VISIBLE);
        view.findViewById(R.id.layout_call_room).setVisibility(View.GONE);

        ((TextView) view.findViewById(R.id.tv_call_waiting_title))
                .setText(R.string.call_title);
        ((TextView) view.findViewById(R.id.tv_call_countdown))
                .setText(getString(R.string.call_countdown, 0));
        ((TextView) view.findViewById(R.id.tv_call_inviting))
                .setText(getString(R.string.call_no_answer, conversationName));
        view.findViewById(R.id.tv_call_expiry).setVisibility(View.GONE);
        ((TextView) view.findViewById(R.id.btn_call_cancel)).setText(R.string.call_close);
    }

    /** Tự nhận cuộc gọi sau 5 giây - mock cho tới khi có backend. */
    private void connect() {
        if (phase != Phase.OUTGOING) {
            return;
        }
        phase = Phase.CONNECTED;
        cancelCountdown();
        handler.removeCallbacks(autoAccept);
        applyConnectedState();
    }

    private void applyConnectedState() {
        View view = getView();
        if (view == null) {
            return;
        }
        view.findViewById(R.id.layout_call_waiting).setVisibility(View.GONE);
        view.findViewById(R.id.layout_call_room).setVisibility(View.VISIBLE);

        ((TextView) view.findViewById(R.id.tv_call_remote_name)).setText(conversationName);
        updateRoomTimer();

        stopBackdropAnimation();
        startRoomTimer();
    }

    private void startRoomTimer() {
        handler.removeCallbacks(roomTick);
        updateRoomTimer();
        handler.postDelayed(roomTick, ROOM_TICK_MS);
    }

    private void updateRoomTimer() {
        View view = getView();
        if (view == null) {
            return;
        }
        ((TextView) view.findViewById(R.id.tv_call_timer)).setText(
                String.format(Locale.getDefault(),
                        getString(R.string.call_room_timer),
                        elapsedSeconds / 60,
                        elapsedSeconds % 60));
    }
}
