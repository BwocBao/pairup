package com.example.pairup.call;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;

/**
 * Màn "Sau khi call video" - Figma 403:3699, hiện khi một cuộc gọi video đã kết nối kết thúc bình thường.
 *
 * <p>Hiện người vừa nói chuyện, thời lượng thật của cuộc gọi (tính từ {@link CallState#acceptedAtMillis}), hai nút đánh giá và hai việc tiếp theo:
 * luyện tiếp với người khác hoặc về trang chủ. Màn gọi bị bỏ khỏi ngăn xếp khi mở màn này (xem {@link #open}), nên Back không quay lại cuộc gọi đã kết thúc.</p>
 *
 * <p>Đánh giá chỉ đổi cách tô nút trên máy: backend chưa có API đánh giá cuộc gọi bạn bè (chỉ có đánh giá buổi "Luyện với người" qua
 * {@code POST /api/match/sessions/{id}/rating}, cần mã buổi mà cuộc gọi không có). Vì vậy không gửi gì lên server và không báo đã lưu.</p>
 */
public class CallSummaryFragment extends Fragment {

    private static final String ARG_NAME = "peerName";
    private static final String ARG_AVATAR = "peerAvatar";
    private static final String ARG_DURATION = "durationSeconds";

    /** 1 thích, -1 không thích, 0 chưa chọn (chỉ để tô nút). */
    private int rated;

    public CallSummaryFragment() {
        super(R.layout.fragment_call_summary);
    }

    public static Bundle argsFor(@Nullable String peerName, @Nullable String peerAvatar, int durationSeconds) {
        Bundle args = new Bundle();
        args.putString(ARG_NAME, peerName == null ? "" : peerName);
        args.putString(ARG_AVATAR, peerAvatar);
        args.putInt(ARG_DURATION, Math.max(0, durationSeconds));
        return args;
    }

    /**
     * Mở màn tổng kết và bỏ màn gọi khỏi ngăn xếp. Dùng chung cho {@link CallFragment} (đang ở màn gọi) và {@code MainActivity}
     * (cuộc gọi kết thúc khi người dùng đã thu nhỏ sang màn khác).
     */
    public static void open(@NonNull NavController nav, @NonNull CallState state) {
        long elapsed = state.acceptedAtMillis > 0
                ? Math.max(0, (System.currentTimeMillis() - state.acceptedAtMillis) / 1000)
                : 0;
        Bundle args = argsFor(state.peerName, state.peerAvatar, (int) Math.min(Integer.MAX_VALUE, elapsed));
        NavOptions options = new NavOptions.Builder()
                .setPopUpTo(R.id.callFragment, true)
                .setEnterAnim(R.anim.fade_in)
                .setExitAnim(R.anim.fade_out)
                .setPopEnterAnim(R.anim.fade_in)
                .setPopExitAnim(R.anim.fade_out)
                .build();
        nav.navigate(R.id.callSummaryFragment, args, options);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        String name = args == null ? "" : args.getString(ARG_NAME, "");
        String avatar = args == null ? null : args.getString(ARG_AVATAR);
        int durationSeconds = args == null ? 0 : args.getInt(ARG_DURATION, 0);

        ChatAvatar.bind(view, avatar, name);
        ((TextView) view.findViewById(R.id.tv_call_summary_name)).setText(name);
        ((TextView) view.findViewById(R.id.tv_call_summary_duration)).setText(durationText(durationSeconds));

        view.findViewById(R.id.btn_call_summary_like).setOnClickListener(v -> rate(1));
        view.findViewById(R.id.btn_call_summary_dislike).setOnClickListener(v -> rate(-1));
        view.findViewById(R.id.btn_call_summary_next).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_call_summary_to_find_partner));
        view.findViewById(R.id.btn_call_summary_home).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_call_summary_to_home));

        render(view);
    }

    private void render(@NonNull View view) {
        // Cả hai nút sáng như Figma khi chưa chọn; chọn bên nào thì bên kia mờ đi để thấy rõ lựa chọn.
        view.findViewById(R.id.btn_call_summary_like).setAlpha(rated == -1 ? 0.35f : 1f);
        view.findViewById(R.id.btn_call_summary_dislike).setAlpha(rated == 1 ? 0.35f : 1f);
    }

    private void rate(int value) {
        rated = value;
        View view = getView();
        if (view != null) {
            render(view);
        }
    }

    @NonNull
    private String durationText(int seconds) {
        if (seconds >= 3600) {
            return getString(R.string.call_summary_talk_hours, seconds / 3600, (seconds % 3600) / 60);
        }
        if (seconds >= 60) {
            return getString(R.string.call_summary_talk_minutes, seconds / 60);
        }
        return getString(R.string.call_summary_talk_seconds, seconds);
    }
}
