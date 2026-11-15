package com.example.pairup.match;

import android.os.Bundle;
import android.view.View;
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
import com.example.pairup.call.ReportUserBottomSheetFragment;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.core.ui.ChatAvatar;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRepository;
import com.example.pairup.data.MatchRepository;
import com.example.pairup.main.MainActivity;
import com.example.pairup.network.ApiModels.Conversation;
import java.util.Locale;

/**
 * Màn kết thúc buổi "Luyện với người": hiện người vừa nói chuyện, lý do kết thúc, thời lượng, rồi các việc tiếp theo: thích hoặc không thích buổi luyện, "Lưu bạn luyện"
 * (gửi lời mời kết bạn), nhắn tin, báo cáo, chặn, tìm bạn luyện khác, đóng.
 *
 * <p>Mở bởi {@code MainActivity#observeMatch} khi {@link MatchState#phase} chuyển sang ENDED (mình bấm kết thúc, người kia kết thúc hoặc Next, mất kết nối quá lâu, bị khóa).
 * Mọi nút dùng {@link MatchState#conversationId} (cuộc trò chuyện riêng của hai người, có từ lúc ghép) và {@link MatchState#sessionId} (để đánh giá). Đóng màn hoặc Back là
 * {@link MatchController#dismiss}, đưa trạng thái về rảnh.</p>
 *
 * <p>Đánh giá chỉ gửi được khi buổi đã kết thúc (server trả 409 SESSION_NOT_ENDED nếu còn đang diễn ra), đánh giá lại thì ghi đè; người kia không thấy mình đánh giá gì.</p>
 */
public class MatchEndedFragment extends Fragment {

    private final MatchRepository matches = new MatchRepository();
    private final ChatRepository chats = new ChatRepository();

    private MatchController controller;
    private MatchState state = new MatchState();
    /** 1 thích, -1 không thích, 0 chưa đánh giá (chỉ để tô nút đã chọn). */
    private int rated;
    private boolean friendRequested;
    private boolean closing;

    public MatchEndedFragment() {
        super(R.layout.fragment_match_ended);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        controller = MatchController.get();
        if (controller.state().getValue() == null || controller.state().getValue().phase != MatchState.Phase.ENDED) {
            close();        // không còn gì để hiện (ví dụ app được mở lại sau khi bị hệ điều hành dọn)
            return;
        }
        state = controller.state().getValue();

        bindActions(view);
        render(view);
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                close();
            }
        });
        // Thời lượng chính thức từ server (API kết thúc) có thể đến sau khi màn đã hiện
        controller.state().observe(getViewLifecycleOwner(), s -> {
            if (s.phase == MatchState.Phase.ENDED) {
                state = s;
                View v = getView();
                if (v != null) {
                    render(v);
                }
            }
        });
    }

    // ------------------------------------------------------------------ hiển thị

    private void render(@NonNull View view) {
        ChatAvatar.bind(view, state.peerAvatar, state.peerName);
        ((TextView) view.findViewById(R.id.tv_match_ended_reason)).setText(reasonText());

        TextView duration = view.findViewById(R.id.tv_match_ended_duration);
        if (state.durationSeconds >= 0) {
            duration.setText(String.format(Locale.getDefault(), getString(R.string.match_ended_duration), state.durationSeconds / 60, state.durationSeconds % 60));
        } else {
            duration.setText(R.string.match_ended_duration_unknown);
        }

        // Không có người để đánh giá, lưu bạn, nhắn tin khi chưa từng có buổi nào (lỗi vào phòng ngay từ đầu vẫn có người kia, nên điều kiện là có mã cuộc trò chuyện)
        boolean hasPeer = state.conversationId > 0;
        view.findViewById(R.id.layout_match_rate).setVisibility(hasPeer && !state.sessionId.isEmpty() ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_match_save_friend).setVisibility(hasPeer ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_match_message).setVisibility(hasPeer ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_match_report).setVisibility(hasPeer ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_match_block).setVisibility(hasPeer ? View.VISIBLE : View.GONE);

        view.findViewById(R.id.btn_match_like).setAlpha(rated == -1 ? 0.35f : 1f);
        view.findViewById(R.id.btn_match_dislike).setAlpha(rated == 1 ? 0.35f : 1f);
        ((TextView) view.findViewById(R.id.tv_match_rate_hint)).setText(rated == 0 ? R.string.match_ended_rate_title : R.string.match_ended_rated);
        TextView save = view.findViewById(R.id.btn_match_save_friend);
        save.setAlpha(friendRequested ? 0.5f : 1f);
    }

    @NonNull
    private String reasonText() {
        switch (state.endReason) {
            case PEER:
                return getString(R.string.match_ended_peer, state.peerName);
            case PEER_NEXT:
                return getString(R.string.match_ended_peer_next, state.peerName);
            case DISCONNECT:
                return getString(R.string.match_ended_disconnect);
            case BANNED:
                return getString(R.string.match_ended_banned);
            case ERROR:
                return state.errorMessage == null ? getString(R.string.match_join_failed) : state.errorMessage;
            case SELF:
            case NONE:
            default:
                return getString(R.string.match_ended_self);
        }
    }

    // ------------------------------------------------------------------ thao tác

    private void bindActions(@NonNull View view) {
        view.findViewById(R.id.btn_match_like).setOnClickListener(v -> rate(1));
        view.findViewById(R.id.btn_match_dislike).setOnClickListener(v -> rate(-1));
        view.findViewById(R.id.btn_match_save_friend).setOnClickListener(v -> saveFriend());
        view.findViewById(R.id.btn_match_message).setOnClickListener(v -> openChat());
        view.findViewById(R.id.btn_match_report).setOnClickListener(v ->
                ReportUserBottomSheetFragment.newInstance(state.peerName, state.conversationId)
                        .show(getChildFragmentManager(), ReportUserBottomSheetFragment.TAG));
        view.findViewById(R.id.btn_match_block).setOnClickListener(v ->
                CallBlockDialogFragment.newInstance(state.peerName, 0, initialOf(state.peerName))
                        .show(getChildFragmentManager(), CallBlockDialogFragment.TAG));
        getChildFragmentManager().setFragmentResultListener(
                CallBlockDialogFragment.REQUEST_KEY, getViewLifecycleOwner(), (requestKey, bundle) -> blockPeer());
        view.findViewById(R.id.btn_match_again).setOnClickListener(v ->
                // Xin quyền camera và micro (nếu chưa có) rồi tìm tiếp. MainActivity#observeMatch thấy SEARCHING khi đang ở màn này thì chuyển sang màn đang tìm.
                ((MainActivity) requireActivity()).withCallPermissions(() -> {
                    controller.dismiss();
                    controller.join();
                }));
        view.findViewById(R.id.btn_match_close).setOnClickListener(v -> close());
    }

    private void rate(int value) {
        if (state.sessionId.isEmpty()) {
            return;
        }
        int previous = rated;
        rated = value;
        View view = getView();
        if (view != null) {
            render(view);
        }
        android.content.Context app = requireContext().getApplicationContext();
        matches.rate(state.sessionId, value, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
            }

            @Override
            public void onError(String message) {
                rated = previous;       // không lưu được: trả nút về như cũ để khỏi nói dối
                View v = getView();
                if (v != null) {
                    render(v);
                }
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** "Lưu bạn luyện": gửi lời mời kết bạn qua cuộc trò chuyện của hai người (người kia đã mời mình trước thì thành bạn ngay). */
    private void saveFriend() {
        if (friendRequested || state.conversationId <= 0) {
            return;
        }
        friendRequested = true;
        View view = getView();
        if (view != null) {
            render(view);
        }
        android.content.Context app = requireContext().getApplicationContext();
        chats.sendFriendRequest(state.conversationId, new AuthRepository.Callback<Conversation>() {
            @Override
            public void onSuccess(Conversation c) {
                boolean friends = c.friendStatus != null && "FRIENDS".equals(c.friendStatus);
                Toast.makeText(app, friends ? R.string.match_ended_friend_done : R.string.match_ended_friend_sent, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                friendRequested = false;
                View v = getView();
                if (v != null) {
                    render(v);
                }
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void openChat() {
        if (state.conversationId <= 0) {
            return;
        }
        Bundle args = ChatFragment.argsFor(state.conversationId, state.peerId, state.peerName, state.peerAvatar, "NONE");
        NavHostFragment.findNavController(this).navigate(R.id.action_match_ended_to_chat, args);
    }

    private void blockPeer() {
        android.content.Context app = requireContext().getApplicationContext();
        String peerName = state.peerName;
        chats.block(state.conversationId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                Toast.makeText(app, app.getString(R.string.call_block_done, peerName), Toast.LENGTH_SHORT).show();
                close();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Đóng màn (một lần): về trạng thái rảnh rồi lùi về màn trước. */
    private void close() {
        if (closing) {
            return;
        }
        closing = true;
        if (controller != null) {
            controller.dismiss();
        }
        NavHostFragment.findNavController(this).navigateUp();
    }

    private static String initialOf(@NonNull String name) {
        return name.isEmpty() ? "?" : new String(Character.toChars(name.codePointAt(0))).toUpperCase();
    }
}
