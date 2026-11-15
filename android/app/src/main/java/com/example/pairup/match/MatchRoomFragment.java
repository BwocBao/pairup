package com.example.pairup.match;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.call.CallBlockDialogFragment;
import com.example.pairup.call.CallOptionsBottomSheetFragment;
import com.example.pairup.call.ReportUserBottomSheetFragment;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRepository;
import java.util.Locale;

/**
 * Phòng "Luyện với người": đang nói chuyện video với người lạ vừa ghép (cùng bố cục với khối "Vào phòng nói chuyện" của {@link com.example.pairup.call.CallFragment}).
 *
 * <p>Chỉ là giao diện: toàn bộ trạng thái và việc gọi API, vào phòng Agora nằm ở {@link MatchController} (sống ngoài màn hình, nên buổi vẫn tiếp tục khi người dùng rời màn này).
 * Màn hiện khi {@link MatchState#phase} là MATCHED: hình người kia ở trên, hình mình ở dưới, tên (kèm "tắt mic" nếu người kia báo tắt), chủ đề chung, đồng hồ tính từ lúc ghép,
 * và hàng nút micro, camera, Next, "...", kết thúc. Người kia chưa vào phòng, mất kết nối, hay đã tắt camera thì có dòng chữ ở giữa khung hình của họ.</p>
 *
 * <p>Các giai đoạn khác do {@code MainActivity#observeMatch} xử lý bằng điều hướng: Next thì sang màn đang tìm, kết thúc (mình hoặc người kia) thì sang màn kết thúc buổi.
 * Nút Back chỉ thu nhỏ (buổi vẫn tiếp tục; mở lại bằng nút "+" hoặc thông báo đang trong cuộc gọi). Nút nhắn tin mở đoạn chat riêng của hai người (có ngay từ lúc ghép),
 * "..." mở báo cáo hoặc chặn.</p>
 */
public class MatchRoomFragment extends Fragment {

    private static final long TICK_MS = 1_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTimer();
            handler.postDelayed(this, TICK_MS);
        }
    };

    private MatchController controller;
    private MatchState state = new MatchState();
    /** Đã gắn hình Agora vào hai khung của lần hiện màn này chưa. */
    private boolean videoAttached;

    public MatchRoomFragment() {
        super(R.layout.fragment_match_room);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        controller = MatchController.get();

        bindActions(view);
        bindOptions();
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                NavHostFragment.findNavController(MatchRoomFragment.this).navigateUp();     // chỉ thu nhỏ: buổi vẫn tiếp tục
            }
        });

        controller.state().observe(getViewLifecycleOwner(), this::render);

        // Phòng cần sáng trong suốt buổi luyện.
        requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        handler.post(tick);
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        releaseVideo();
        Activity activity = getActivity();
        if (activity != null) {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        super.onDestroyView();
    }

    // ------------------------------------------------------------------ hiển thị theo trạng thái

    private void render(@NonNull MatchState newState) {
        View view = getView();
        if (view == null) {
            return;
        }
        state = newState;
        if (newState.phase != MatchState.Phase.MATCHED) {
            // Next, kết thúc, hết phiên: MainActivity#observeMatch điều hướng đi (hàm route an toàn khi gọi từ hai nơi); gọi thêm ở đây cho trường hợp màn phòng
            // nằm dưới một màn khác (ví dụ đoạn chat) và buổi đã đổi giai đoạn trong lúc đó. Trả khung hình lại cho SDK.
            releaseVideo();
            MatchNavigation.route(NavHostFragment.findNavController(this), newState, false);
            return;
        }
        ((TextView) view.findViewById(R.id.tv_match_remote_name)).setText(
                newState.isPeerMicOff() ? getString(R.string.call_peer_name_mic_off, newState.peerName) : newState.peerName);

        TextView topic = view.findViewById(R.id.tv_match_topic);
        String topicName = MatchTopicNames.nameOf(requireContext(), newState.topic);
        topic.setText(topicName);
        topic.setVisibility(topicName == null ? View.GONE : View.VISIBLE);

        // Giữa khung của người kia: chờ họ vào phòng, họ mất kết nối, hoặc họ đã tắt camera (SDK giữ nguyên khung hình cuối nên phải ẩn khung và ghi rõ)
        TextView waiting = view.findViewById(R.id.tv_match_remote_waiting);
        boolean peerCameraOff = newState.remoteJoined && newState.isPeerCameraOff();
        if (newState.peerDisconnected) {
            waiting.setText(getString(R.string.match_peer_disconnected, newState.peerName));
        } else if (!newState.remoteJoined) {
            waiting.setText(getString(R.string.call_waiting_peer, newState.peerName));
        } else if (peerCameraOff) {
            waiting.setText(getString(R.string.call_peer_camera_off, newState.peerName));
        }
        boolean showWaiting = newState.peerDisconnected || !newState.remoteJoined || peerCameraOff;
        waiting.setVisibility(showWaiting ? View.VISIBLE : View.GONE);
        FrameLayout remote = view.findViewById(R.id.fl_match_remote);
        for (int i = 0; i < remote.getChildCount(); i++) {
            remote.getChildAt(i).setVisibility(peerCameraOff || newState.peerDisconnected ? View.INVISIBLE : View.VISIBLE);
        }

        ((ImageButton) view.findViewById(R.id.btn_match_mic)).setImageResource(newState.micOn ? R.drawable.ic_call_mic : R.drawable.ic_call_mic_off);
        ((ImageButton) view.findViewById(R.id.btn_match_camera)).setImageResource(newState.cameraOn ? R.drawable.ic_call_camera : R.drawable.ic_call_camera_off);

        if (!videoAttached) {
            videoAttached = true;
            controller.attachVideo(view.findViewById(R.id.fl_match_self), view.findViewById(R.id.fl_match_remote));
        }
        // Tắt camera thì SDK ngừng gửi hình và khung giữ nguyên khung hình cuối: ẩn khung của mình cho khỏi tưởng vẫn đang quay
        FrameLayout self = view.findViewById(R.id.fl_match_self);
        for (int i = 0; i < self.getChildCount(); i++) {
            self.getChildAt(i).setVisibility(newState.cameraOn ? View.VISIBLE : View.INVISIBLE);
        }
        updateTimer();
    }

    /** Rời khỏi trạng thái có video: tháo hình khỏi hai khung (SurfaceView sẽ bị hủy cùng màn hình). */
    private void releaseVideo() {
        if (videoAttached) {
            controller.detachVideo();
            videoAttached = false;
        }
    }

    /** Mỗi giây: đồng hồ trong phòng, tính từ lúc ghép. */
    private void updateTimer() {
        View view = getView();
        if (view == null || state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        long elapsed = state.startedAtMillis > 0 ? Math.max(0, (System.currentTimeMillis() - state.startedAtMillis) / 1000) : 0;
        ((TextView) view.findViewById(R.id.tv_match_timer)).setText(
                String.format(Locale.getDefault(), getString(R.string.call_room_timer), elapsed / 60, elapsed % 60));
    }

    // ------------------------------------------------------------------ thao tác

    private void bindActions(@NonNull View view) {
        view.findViewById(R.id.btn_match_mic).setOnClickListener(v -> controller.toggleMic());
        view.findViewById(R.id.btn_match_camera).setOnClickListener(v -> controller.toggleCamera());
        view.findViewById(R.id.btn_match_next).setOnClickListener(v -> controller.next());
        view.findViewById(R.id.btn_match_end).setOnClickListener(v -> controller.end());
        view.findViewById(R.id.btn_match_more).setOnClickListener(v ->
                new CallOptionsBottomSheetFragment().show(getChildFragmentManager(), CallOptionsBottomSheetFragment.TAG));

        // Mở đoạn chat riêng của hai người (đã có từ lúc ghép): màn phòng thu nhỏ, buổi vẫn tiếp tục
        view.findViewById(R.id.btn_match_chat).setOnClickListener(v -> {
            if (state.phase != MatchState.Phase.MATCHED || state.conversationId <= 0) {
                return;
            }
            Bundle args = ChatFragment.argsFor(state.conversationId, state.peerId, state.peerName, state.peerAvatar, "NONE");
            NavHostFragment.findNavController(this).navigate(R.id.action_match_room_to_chat, args);
        });
    }

    /** Nhận hành động từ sheet "..." (báo cáo, chặn) và kết quả từ dialog chặn. */
    private void bindOptions() {
        getChildFragmentManager().setFragmentResultListener(
                CallOptionsBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> handleOption(bundle.getString(CallOptionsBottomSheetFragment.RESULT_ACTION)));
        getChildFragmentManager().setFragmentResultListener(
                CallBlockDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> blockPeer());
    }

    private void handleOption(@Nullable String action) {
        if (action == null || state.phase != MatchState.Phase.MATCHED) {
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

    /**
     * Chặn người kia qua API chặn của cuộc trò chuyện (server kết thúc buổi cho cả hai bên). Thành công thì kết thúc luôn ở máy này (lệnh kết thúc gửi thừa vô hại).
     * Lỗi thì giữ nguyên buổi và báo lý do.
     */
    private void blockPeer() {
        long conversationId = state.conversationId;
        String peerName = state.peerName;
        // Application context: gọi API xong có thể đã rời màn này, không giữ Fragment đã hủy
        android.content.Context app = requireContext().getApplicationContext();
        new ChatRepository().block(conversationId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                Toast.makeText(app, app.getString(R.string.call_block_done, peerName), Toast.LENGTH_SHORT).show();
                controller.end();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static String initialOf(@NonNull String name) {
        return name.isEmpty() ? "?" : new String(Character.toChars(name.codePointAt(0))).toUpperCase();
    }
}
