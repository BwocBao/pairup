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
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.core.ui.ChatAvatar;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRepository;
import com.example.pairup.main.MainActivity;

import java.io.IOException;
import java.util.Locale;

/**
 * Màn gọi video - Figma 349:1495 (Mời luyện lại), 349:1531 (Không nhận cuộc gọi) và 403:3104 (Vào phòng nói chuyện).
 *
 * <p>Chỉ là giao diện: toàn bộ trạng thái và việc gọi API / vào phòng Agora nằm ở {@link CallController} (sống ngoài màn hình, nên cuộc gọi không mất khi
 * người dùng rời màn này). Màn hiện theo {@link CallState#phase}:</p>
 * <ul>
 *   <li>{@code OUTGOING}: "Đang mời X..." và đếm ngược tới lúc hết đổ chuông; nút "Hủy lời mời".</li>
 *   <li>{@code INCOMING}: "X đang gọi bạn..." với nút "Trả lời" và "Từ chối".</li>
 *   <li>{@code CONNECTED}: hai khung video thật (người kia ở trên, mình ở dưới), đồng hồ tính từ lúc nhận, nút mic, camera, "...", gác máy.</li>
 *   <li>{@code ENDED}: bình thường thì đóng màn; còn lại hiện lý do (người kia chưa thể nhận, cuộc gọi đã kết thúc, lỗi) kèm nút "Đóng".</li>
 * </ul>
 *
 * <p>Nút Back lúc đang nói chuyện chỉ thu nhỏ (cuộc gọi vẫn tiếp tục, nút gọi trong đoạn chat đưa quay lại); lúc đang mời hoặc có người gọi thì Back là hủy hoặc từ chối.
 * Nền là GIF mờ 50% phủ toàn màn hình kèm hiệu ứng Ken Burns.</p>
 */
public class CallFragment extends Fragment {

    private static final long TICK_MS = 1_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTimers();
            handler.postDelayed(this, TICK_MS);
        }
    };

    private CallController controller;
    private CallState state = new CallState();

    private AnimatedImageDrawable animatedBackdrop;
    private AnimatorSet kenBurns;
    /** Đã gắn hình Agora vào hai khung của lần hiện màn này chưa. */
    private boolean videoAttached;
    private boolean closing;

    public CallFragment() {
        super(R.layout.fragment_call);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        controller = CallController.get();

        bindActions(view);
        bindOptions();
        setupBackdrop(view);
        applyContentInsets(view);
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (state.phase == CallState.Phase.OUTGOING || state.phase == CallState.Phase.INCOMING) {
                    controller.declineOrEnd();
                } else if (state.phase == CallState.Phase.ENDED) {
                    controller.dismiss();
                    navigateUp();
                } else {
                    navigateUp();
                }
            }
        });

        controller.state().observe(getViewLifecycleOwner(), this::render);

        // Màn gọi cần sáng trong suốt cuộc gọi.
        requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        handler.post(tick);
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        if (videoAttached) {
            controller.detachVideo();
            videoAttached = false;
        }
        stopBackdropAnimation();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedBackdrop != null) {
            animatedBackdrop.stop();
            animatedBackdrop = null;
        }
        Activity activity = getActivity();
        if (activity != null) {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        super.onDestroyView();
    }

    // ------------------------------------------------------------------ hiển thị theo trạng thái

    private void render(@NonNull CallState newState) {
        View view = getView();
        if (view == null) {
            return;
        }
        state = newState;
        switch (newState.phase) {
            case OUTGOING:
                showWaiting(view, getString(R.string.call_title), getString(R.string.call_inviting, newState.peerName), true, false, R.string.call_cancel_invite);
                break;
            case INCOMING:
                showWaiting(view, getString(R.string.call_incoming_title), getString(R.string.call_incoming_text, newState.peerName), true, true, R.string.call_decline);
                break;
            case CONNECTED:
                showRoom(view, newState);
                break;
            case ENDED:
                renderEnded(view, newState);
                break;
            case IDLE:
            default:
                // không còn cuộc gọi nào (ví dụ vừa đăng xuất): không có gì để hiện
                navigateUp();
                break;
        }
        updateTimers();
    }

    private void showWaiting(@NonNull View view, String title, String text, boolean showCountdown, boolean incoming, int cancelLabel) {
        view.findViewById(R.id.layout_call_waiting).setVisibility(View.VISIBLE);
        view.findViewById(R.id.layout_call_room).setVisibility(View.GONE);
        view.findViewById(R.id.iv_call_backdrop).setVisibility(View.VISIBLE);
        releaseVideo();

        ((TextView) view.findViewById(R.id.tv_call_waiting_title)).setText(title);
        ((TextView) view.findViewById(R.id.tv_call_inviting)).setText(text);
        ChatAvatar.bind(view, state.peerAvatar, state.peerName);
        view.findViewById(R.id.tv_call_countdown).setVisibility(showCountdown ? View.VISIBLE : View.INVISIBLE);
        view.findViewById(R.id.tv_call_expiry).setVisibility(showCountdown && !incoming ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_call_accept).setVisibility(incoming ? View.VISIBLE : View.GONE);

        TextView cancel = view.findViewById(R.id.btn_call_cancel);
        cancel.setText(cancelLabel);
        cancel.setBackgroundResource(incoming ? R.drawable.bg_call_decline : R.drawable.bg_call_button);
    }

    private void renderEnded(@NonNull View view, @NonNull CallState ended) {
        if (ended.endReason == CallState.EndReason.ENDED || ended.endReason == CallState.EndReason.NONE) {
            // Đã nói chuyện thật (có lúc nhận cuộc gọi) thì mở màn tổng kết; hủy lời mời / từ chối trước khi kết nối thì chỉ đóng màn.
            if (ended.acceptedAtMillis > 0) {
                openSummary(ended);
                return;
            }
            controller.dismiss();
            navigateUp();
            return;
        }
        String message;
        switch (ended.endReason) {
            case UNAVAILABLE:
                message = getString(R.string.call_no_answer, ended.peerName);
                break;
            case MISSED:
                message = getString(R.string.call_missed);
                break;
            default:
                message = ended.errorMessage == null ? getString(R.string.call_join_failed) : ended.errorMessage;
                break;
        }
        // Có người gọi mà mình chưa nhận: tiêu đề "Cuộc gọi nhỡ"; "Mời luyện" chỉ đúng khi chính mình là người mời
        String title = getString(ended.endReason == CallState.EndReason.MISSED ? R.string.call_missed_title : R.string.call_title);
        showWaiting(view, title, message, false, false, R.string.call_close);
        ((TextView) view.findViewById(R.id.tv_call_countdown)).setText(getString(R.string.call_countdown, 0));
        view.findViewById(R.id.tv_call_countdown).setVisibility(View.VISIBLE);
    }

    private void showRoom(@NonNull View view, @NonNull CallState connected) {
        view.findViewById(R.id.layout_call_waiting).setVisibility(View.GONE);
        view.findViewById(R.id.layout_call_room).setVisibility(View.VISIBLE);
        // Vào phòng thì nền GIF của màn chờ không còn dùng nữa (Figma 403:3104).
        view.findViewById(R.id.iv_call_backdrop).setVisibility(View.GONE);
        stopBackdropAnimation();

        // Người kia báo tắt mic: ghi ngay trên nhãn tên (họ vẫn thấy hình nên không có dấu hiệu nào khác)
        ((TextView) view.findViewById(R.id.tv_call_remote_name)).setText(
                connected.isPeerMicOff() ? getString(R.string.call_peer_name_mic_off, connected.peerName) : connected.peerName);
        // Giữa khung của người kia: chờ họ vào phòng, hoặc họ đã tắt camera (SDK giữ nguyên khung hình cuối nên phải ẩn khung và ghi rõ)
        TextView waiting = view.findViewById(R.id.tv_call_remote_waiting);
        boolean peerCameraOff = connected.remoteJoined && connected.isPeerCameraOff();
        if (!connected.remoteJoined) {
            waiting.setText(getString(R.string.call_waiting_peer, connected.peerName));
        } else if (peerCameraOff) {
            waiting.setText(getString(R.string.call_peer_camera_off, connected.peerName));
        }
        waiting.setVisibility(!connected.remoteJoined || peerCameraOff ? View.VISIBLE : View.GONE);
        FrameLayout remote = view.findViewById(R.id.fl_call_remote);
        for (int i = 0; i < remote.getChildCount(); i++) {
            remote.getChildAt(i).setVisibility(peerCameraOff ? View.INVISIBLE : View.VISIBLE);
        }
        ((ImageButton) view.findViewById(R.id.btn_call_mic)).setImageResource(connected.micOn ? R.drawable.ic_call_mic : R.drawable.ic_call_mic_off);
        ((ImageButton) view.findViewById(R.id.btn_call_camera)).setImageResource(connected.cameraOn ? R.drawable.ic_call_camera : R.drawable.ic_call_camera_off);

        if (!videoAttached) {
            videoAttached = true;
            controller.attachVideo(view.findViewById(R.id.fl_call_self), view.findViewById(R.id.fl_call_remote));
        }
        // Tắt camera thì SDK ngừng gửi hình và khung giữ nguyên khung hình cuối: ẩn khung hình của mình cho khỏi tưởng vẫn đang quay
        FrameLayout self = view.findViewById(R.id.fl_call_self);
        for (int i = 0; i < self.getChildCount(); i++) {
            self.getChildAt(i).setVisibility(connected.cameraOn ? View.VISIBLE : View.INVISIBLE);
        }
    }

    /** Rời khỏi trạng thái có video: tháo hình khỏi hai khung (SurfaceView sẽ bị hủy cùng màn hình). */
    private void releaseVideo() {
        if (videoAttached) {
            controller.detachVideo();
            videoAttached = false;
        }
    }

    /** Mỗi giây: đếm ngược lúc đổ chuông, hoặc đồng hồ trong phòng. */
    private void updateTimers() {
        View view = getView();
        if (view == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (state.phase == CallState.Phase.OUTGOING || state.phase == CallState.Phase.INCOMING) {
            long remainingMs = state.expiresAtMillis > 0 ? state.expiresAtMillis - now : 0;
            int seconds = (int) Math.max(0, Math.min(60, (remainingMs + 999) / 1000));
            ((TextView) view.findViewById(R.id.tv_call_countdown)).setText(getString(R.string.call_countdown, seconds));
        } else if (state.phase == CallState.Phase.CONNECTED) {
            long elapsed = state.acceptedAtMillis > 0 ? Math.max(0, (now - state.acceptedAtMillis) / 1000) : 0;
            ((TextView) view.findViewById(R.id.tv_call_timer)).setText(
                    String.format(Locale.getDefault(), getString(R.string.call_room_timer), elapsed / 60, elapsed % 60));
        }
    }

    // ------------------------------------------------------------------ thao tác

    private void bindActions(@NonNull View view) {
        // Nút X và nút dưới cùng: hủy lời mời / từ chối / đóng, tùy trạng thái
        View.OnClickListener closeOrDecline = v -> {
            if (state.phase == CallState.Phase.ENDED) {
                controller.dismiss();
                navigateUp();
            } else {
                controller.declineOrEnd();
            }
        };
        view.findViewById(R.id.btn_call_close).setOnClickListener(closeOrDecline);
        view.findViewById(R.id.btn_call_cancel).setOnClickListener(closeOrDecline);
        view.findViewById(R.id.btn_call_end).setOnClickListener(v -> controller.declineOrEnd());

        view.findViewById(R.id.btn_call_accept).setOnClickListener(v ->
                ((MainActivity) requireActivity()).withCallPermissions(controller::accept));

        // Mở đoạn chat trong lúc gọi: thu nhỏ màn gọi, cuộc gọi vẫn tiếp tục. Đoạn chat nhận ra đang gọi nên header thành thẻ xanh,
        // nút quay lại đưa về màn gọi (Figma 403:3173).
        view.findViewById(R.id.btn_call_chat).setOnClickListener(v -> openChat());

        view.findViewById(R.id.btn_call_mic).setOnClickListener(v -> controller.toggleMic());
        view.findViewById(R.id.btn_call_camera).setOnClickListener(v -> controller.toggleCamera());

        view.findViewById(R.id.btn_call_more).setOnClickListener(v ->
                new CallOptionsBottomSheetFragment()
                        .show(getChildFragmentManager(), CallOptionsBottomSheetFragment.TAG));
    }

    /** Nhận hành động từ sheet "..." và kết quả từ dialog chặn. */
    private void bindOptions() {
        getChildFragmentManager().setFragmentResultListener(
                CallOptionsBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> handleOption(
                        bundle.getString(CallOptionsBottomSheetFragment.RESULT_ACTION)));

        getChildFragmentManager().setFragmentResultListener(
                CallBlockDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> blockPeer());
    }

    /**
     * Chặn người đang gọi qua API chặn của cuộc trò chuyện. Chặn thành công thì server kết thúc cuộc gọi cho cả hai bên,
     * nên ở đây cũng gác máy luôn (lệnh kết thúc gửi thừa cũng vô hại). Lỗi thì giữ nguyên cuộc gọi và báo lý do.
     */
    private void blockPeer() {
        long conversationId = state.conversationId;
        String peerName = state.peerName;
        // Application context: gọi API xong có thể đã rời màn gọi, không giữ Fragment đã hủy
        android.content.Context app = requireContext().getApplicationContext();
        new ChatRepository().block(conversationId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                Toast.makeText(app, app.getString(R.string.call_block_done, peerName), Toast.LENGTH_SHORT).show();
                controller.declineOrEnd();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void handleOption(@Nullable String action) {
        if (action == null) {
            return;
        }
        switch (action) {
            case CallOptionsBottomSheetFragment.ACTION_REPORT:
                ReportUserBottomSheetFragment.newInstance(state.peerName, state.conversationId)
                        .show(getChildFragmentManager(), ReportUserBottomSheetFragment.TAG);
                break;
            case CallOptionsBottomSheetFragment.ACTION_BLOCK:
                CallBlockDialogFragment.newInstance(state.peerName, 0, initialOf(state.peerName))
                        .show(getChildFragmentManager(), CallBlockDialogFragment.TAG);
                break;
            default:
                break;
        }
    }

    private static String initialOf(@NonNull String name) {
        return name.isEmpty() ? "?" : new String(Character.toChars(name.codePointAt(0))).toUpperCase();
    }

    /** Đóng màn gọi (một lần: dismiss() phát thêm trạng thái IDLE, không được đóng thêm màn đoạn chat bên dưới). */
    private void navigateUp() {
        if (closing) {
            return;
        }
        closing = true;
        NavHostFragment.findNavController(this).navigateUp();
    }

    /**
     * Cuộc gọi đã nói chuyện xong: mở màn tổng kết (Figma 403:3699) thay cho việc đóng màn gọi. Đánh dấu {@code closing} trước khi
     * {@link CallController#dismiss()} phát trạng thái IDLE, để observer không đóng thêm lần nữa.
     */
    private void openSummary(@NonNull CallState ended) {
        if (closing) {
            return;
        }
        closing = true;
        controller.dismiss();
        CallSummaryFragment.open(NavHostFragment.findNavController(this), ended);
    }

    /**
     * Mở đoạn chat của người đang gọi. Cuộc gọi thường bắt đầu từ đoạn chat nên chỉ cần đóng màn gọi để lộ đoạn chat bên dưới;
     * nếu màn gọi mở từ chỗ khác (cuộc gọi đến) thì mở đoạn chat lên trên, để nút quay lại của đoạn chat về đúng màn gọi.
     */
    private void openChat() {
        NavController nav = NavHostFragment.findNavController(this);
        NavBackStackEntry previous = nav.getPreviousBackStackEntry();
        boolean previousIsThisChat = previous != null
                && previous.getDestination().getId() == R.id.chatThreadFragment
                && previous.getArguments() != null
                && previous.getArguments().getLong(ChatFragment.ARG_ID) == state.conversationId;
        if (previousIsThisChat) {
            navigateUp();
            return;
        }
        nav.navigate(R.id.chatThreadFragment,
                ChatFragment.argsFor(state.conversationId, state.peerId, state.peerName, state.peerAvatar, "NONE"));
    }

    /**
     * Nền GIF phủ toàn màn hình (kể cả thanh trạng thái/thanh điều hướng), còn hai khối nội dung thụt vào đúng vùng an toàn để guideline đo đúng 850px như Figma.
     */
    private void applyContentInsets(@NonNull View view) {
        View waiting = view.findViewById(R.id.layout_call_waiting);
        View room = view.findViewById(R.id.layout_call_room);

        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            applyContentMargins(waiting, bars);
            applyContentMargins(room, bars);
            return insets;
        });
        ViewCompat.requestApplyInsets(view);
    }

    private void applyContentMargins(@NonNull View content, @NonNull Insets bars) {
        ViewGroup.LayoutParams params = content.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
        margins.setMargins(bars.left, bars.top, bars.right, bars.bottom);
        content.setLayoutParams(margins);
    }

    // ------------------------------------------------------------------ nền động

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
        // Bắt đầu ở 1.12 để ảnh luôn phủ kín màn hình kể cả khi dịch chuyển.
        ObjectAnimator zoomX = ObjectAnimator.ofFloat(backdrop, View.SCALE_X, 1.12f, 1.24f);
        ObjectAnimator zoomY = ObjectAnimator.ofFloat(backdrop, View.SCALE_Y, 1.12f, 1.24f);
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
}
