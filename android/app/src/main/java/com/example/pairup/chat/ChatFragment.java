package com.example.pairup.chat;

import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.pairup.R;

/**
 * Màn Đoạn chat - Figma 361:1763.
 *
 * <p>Mở khi chạm một cuộc trò chuyện ở tab Tin nhắn hoặc màn Tìm chat.
 * Tin nhắn mẫu nằm trong {@link ChatSampleData}; tin nhắn tiếng Anh có hàng
 * "Dịch" để mở bản dịch tiếng Việt, và thẻ lịch hẹn nằm ngay trong đoạn chat.</p>
 *
 * <p>Nút "..." mở bottom sheet tùy chọn - Figma 346:1530.</p>
 */
public class ChatFragment extends Fragment {

    public static final String ARG_NAME = "conversationName";
    public static final String ARG_AVATAR_RES = "avatarRes";
    public static final String ARG_AVATAR_LETTER = "avatarLetter";

    private static final String DEFAULT_NAME = "Hana";

    private ChatThreadAdapter adapter;
    private RecyclerView threadView;
    private EditText input;

    private String conversationName = DEFAULT_NAME;
    private int conversationAvatarRes;
    private String conversationAvatarLetter;

    public ChatFragment() {
        super(R.layout.fragment_chat_thread);
    }

    /** Đóng gói tên/avatar của cuộc trò chuyện để mở màn Đoạn chat. */
    @NonNull
    public static Bundle argsFor(@NonNull ChatConversation conversation) {
        Bundle args = new Bundle();
        args.putString(ARG_NAME, conversation.name);
        args.putInt(ARG_AVATAR_RES, conversation.avatarRes);
        args.putString(ARG_AVATAR_LETTER, conversation.avatarLetter);
        return args;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        bindHeader(view);
        bindOptions();

        threadView = view.findViewById(R.id.rv_chat_thread);
        threadView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new ChatThreadAdapter(ChatSampleData.messages(requireContext()));
        threadView.setAdapter(adapter);

        // App vẽ edge-to-edge nên bàn phím không tự đẩy layout lên: trừ inset bàn phím
        // (đã trừ phần thanh hệ thống mà MainActivity đã padding) để ô nhập luôn hiện.
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, 0, 0, Math.max(0, ime.bottom - bars.bottom));
            threadView.post(() ->
                    threadView.scrollToPosition(adapter.getItemCount() - 1));
            return insets;
        });

        input = view.findViewById(R.id.et_chat_input);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage();
                return true;
            }
            return false;
        });
        view.findViewById(R.id.btn_chat_send).setOnClickListener(v -> sendMessage());
    }

    private void bindHeader(@NonNull View view) {
        Bundle args = getArguments();
        conversationName = args != null ? args.getString(ARG_NAME, DEFAULT_NAME) : DEFAULT_NAME;
        conversationAvatarRes = args != null ? args.getInt(ARG_AVATAR_RES, 0) : 0;
        conversationAvatarLetter = args != null ? args.getString(ARG_AVATAR_LETTER) : null;

        ((TextView) view.findViewById(R.id.tv_chat_name)).setText(conversationName);
        ChatAvatar.bind(view, conversationAvatarRes, conversationAvatarLetter);

        view.findViewById(R.id.btn_chat_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        // TODO: gọi thoại chưa có backend.
        view.findViewById(R.id.btn_chat_call).setOnClickListener(v -> {
        });

        view.findViewById(R.id.btn_chat_more).setOnClickListener(v ->
                new ChatOptionsBottomSheetFragment()
                        .show(getChildFragmentManager(), ChatOptionsBottomSheetFragment.TAG));
    }

    /** Nhận hành động từ bottom sheet "..." và mở dialog/màn hình tương ứng. */
    private void bindOptions() {
        getChildFragmentManager().setFragmentResultListener(
                ChatOptionsBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> handleOption(
                        bundle.getString(ChatOptionsBottomSheetFragment.RESULT_ACTION)));
    }

    private void handleOption(@Nullable String action) {
        if (action == null) {
            return;
        }
        switch (action) {
            case ChatOptionsBottomSheetFragment.ACTION_CANCEL_PRACTICE:
                CancelPracticeDialogFragment
                        .newInstance(conversationName, conversationAvatarRes, conversationAvatarLetter)
                        .show(getChildFragmentManager(), CancelPracticeDialogFragment.TAG);
                break;
            case ChatOptionsBottomSheetFragment.ACTION_BLOCK:
                BlockUserDialogFragment
                        .newInstance(conversationName, conversationAvatarRes, conversationAvatarLetter)
                        .show(getChildFragmentManager(), BlockUserDialogFragment.TAG);
                break;
            case ChatOptionsBottomSheetFragment.ACTION_SCHEDULE:
                NavHostFragment.findNavController(this)
                        .navigate(R.id.action_chat_to_schedule);
                break;
            default:
                break;
        }
    }

    /** Gửi tin nhắn trên máy; sẽ thay bằng API gửi tin khi backend sẵn sàng. */
    private void sendMessage() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        adapter.addMessage(ChatMessage.outgoing(text));
        input.setText("");
        threadView.scrollToPosition(adapter.getItemCount() - 1);
    }
}
