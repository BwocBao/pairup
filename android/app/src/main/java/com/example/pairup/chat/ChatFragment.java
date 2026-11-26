package com.example.pairup.chat;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.pairup.R;
import com.example.pairup.call.CallController;
import com.example.pairup.call.CallState;
import com.example.pairup.call.ReportUserBottomSheetFragment;
import com.example.pairup.core.reminder.ReminderScheduler;
import com.example.pairup.main.MainActivity;
import com.example.pairup.core.ui.ChatAvatar;
import java.util.List;

/**
 * Màn Đoạn chat - Figma 361:1763.
 *
 * <p>Mở khi chạm một cuộc trò chuyện ở tab Tin nhắn hoặc màn Tìm chat. Tin nhắn thật: lịch sử từ server, gửi và nhận thời gian thực qua
 * WebSocket, "đang nhập", "đã xem", gửi lại tin lỗi, cuộn lên để tải tin cũ ({@link ChatViewModel}). Tin nhắn tiếng Anh sẽ có hàng "Dịch"
 * khi làm xong dịch trên máy (ML Kit); thẻ lịch hẹn chưa có API. "Hủy bạn luyện" trong menu mở CancelPracticeDialogFragment và gọi ChatViewModel#unfriend (DELETE .../friend).</p>
 *
 * <p>Nút "..." mở bottom sheet tùy chọn - Figma 346:1530. Chặn người kia gọi API chặn; đoạn chat chuyển sang trạng thái bị chặn
 * - Figma 337:1616: ô nhập được thay bằng khối "Bỏ chặn"/"Hủy" ở đáy. Nếu NGƯỜI KIA chặn mình thì ô nhập cũng bị thay, kèm câu
 * "Bạn không thể trả lời cuộc trò chuyện này" và không có nút bỏ chặn.</p>
 */
public class ChatFragment extends Fragment {

    public static final String ARG_ID = "conversationId";
    public static final String ARG_PEER_ID = "peerId";
    public static final String ARG_NAME = "conversationName";
    public static final String ARG_AVATAR_URL = "avatarUrl";
    public static final String ARG_AVATAR_RES = "avatarRes";
    public static final String ARG_AVATAR_LETTER = "avatarLetter";
    public static final String ARG_BLOCK_STATUS = "blockStatus";

    private static final String DEFAULT_NAME = "?";

    private ChatViewModel viewModel;
    private ChatThreadAdapter adapter;
    private RecyclerView threadView;
    private LinearLayoutManager layoutManager;
    private EditText input;

    private String conversationName = DEFAULT_NAME;
    private String avatarUrl;
    private String conversationAvatarLetter;
    private String blockStatus = "NONE";
    /** NONE, REQUEST_SENT, REQUEST_RECEIVED, FRIENDS; null khi chưa tải xong. */
    private String friendStatus;
    /** Người kia đang online với mình (bạn bè, đang mở app, chưa tắt công tắc): hiện dòng "Online" và chấm xanh ở đầu đoạn chat. */
    private boolean peerOnline;
    private boolean firstLoad = true;
    /** Khóa của tin đầu tiên đang thấy khi bắt đầu tải tin cũ: để giữ nguyên vị trí cuộn sau khi tin cũ được chèn lên trên. */
    @Nullable
    private String anchorKey;
    private boolean expectBlockToast;
    private boolean expectUnblockToast;
    /** Mốc giờ của lịch đang sửa (nút "Thay đổi"): đặt lịch mới xong thì hủy lịch cũ. 0 khi đặt lịch mới. */
    private long changingAppointmentMillis;

    /** Đang gọi với chính người của đoạn chat này: header thành thẻ xanh "Đang trong phòng" (Figma 403:3173). */
    private boolean inCall;
    @Nullable
    private CallState callState;
    private final Handler callTickHandler = new Handler(Looper.getMainLooper());
    private final Runnable callTick = new Runnable() {
        @Override
        public void run() {
            updateCallSubtitle();
            if (inCall) {
                callTickHandler.postDelayed(this, 1_000L);
            }
        }
    };

    /**
     * Bộ chọn ảnh của hệ thống (không cần xin quyền đọc ảnh), chỉ cho chọn ảnh. Chọn xong thì gửi ngay một tin ảnh; thoát không chọn thì {@code uri} là null.
     * Phải khai báo ở đây (trước khi Fragment bắt đầu), không đăng ký sau trong onViewCreated.
     */
    private final ActivityResultLauncher<PickVisualMediaRequest> imagePicker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null && viewModel != null) {
                    viewModel.sendImage(uri);
                }
            });

    public ChatFragment() {
        super(R.layout.fragment_chat_thread);
    }

    /** Đóng gói thông tin cuộc trò chuyện để mở màn Đoạn chat. */
    @NonNull
    public static Bundle argsFor(@NonNull ChatConversation conversation) {
        return argsFor(conversation.id, conversation.peerId, conversation.name, conversation.avatarUrl, conversation.blockStatus);
    }

    /** Như trên, từ các giá trị rời (mở đoạn chat từ màn Thông báo, nơi chỉ có dữ liệu thô của server). */
    @NonNull
    public static Bundle argsFor(long conversationId, long peerId, @NonNull String name, @Nullable String avatarUrl, @NonNull String blockStatus) {
        Bundle args = new Bundle();
        args.putLong(ARG_ID, conversationId);
        args.putLong(ARG_PEER_ID, peerId);
        args.putString(ARG_NAME, name);
        args.putString(ARG_AVATAR_URL, avatarUrl);
        args.putInt(ARG_AVATAR_RES, 0);
        args.putString(ARG_AVATAR_LETTER, name.isEmpty() ? "?" : new String(Character.toChars(name.codePointAt(0))).toUpperCase());
        args.putString(ARG_BLOCK_STATUS, blockStatus);
        return args;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = requireArguments();
        long conversationId = args.getLong(ARG_ID);
        long peerId = args.getLong(ARG_PEER_ID);
        blockStatus = args.getString(ARG_BLOCK_STATUS, "NONE");
        viewModel = new ViewModelProvider(this,
                new ChatViewModel.Factory(requireActivity().getApplication(), conversationId, peerId, blockStatus))
                .get(ChatViewModel.class);

        bindHeader(view);
        bindOptions();
        bindBlockedPanel(view);
        bindFriendBar(view);

        threadView = view.findViewById(R.id.rv_chat_thread);
        layoutManager = new LinearLayoutManager(requireContext());
        threadView.setLayoutManager(layoutManager);
        adapter = new ChatThreadAdapter(
                clientMsgId -> viewModel.retry(clientMsgId),
                new ChatThreadAdapter.OnAppointmentActionListener() {
                    @Override
                    public void onCancelAppointment(long atMillis) {
                        cancelAppointment(atMillis);
                    }

                    @Override
                    public void onChangeAppointment(long atMillis) {
                        changeAppointment(atMillis);
                    }

                    @Override
                    public boolean isReminderSet(long atMillis) {
                        return ReminderScheduler.hasAppointment(requireContext(), atMillis);
                    }

                    @Override
                    public void onToggleReminder(long atMillis) {
                        toggleReminder(atMillis);
                    }
                },
                this::showMessageActions,
                viewModel::onTranslate,
                this::openImagePreview,
                avatarUrl,
                conversationName);
        threadView.setAdapter(adapter);
        threadView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // kéo lên gần đầu danh sách thì tải tin cũ hơn
                if (dy < 0 && layoutManager.findFirstVisibleItemPosition() <= 2 && viewModel.hasMoreOlder()) {
                    anchorKey = firstMessageKeyOnScreen();
                    viewModel.loadOlder();
                }
            }
        });

        // App vẽ edge-to-edge nên bàn phím không tự đẩy layout lên: trừ inset bàn phím
        // (đã trừ phần thanh hệ thống mà MainActivity đã padding) để ô nhập luôn hiện.
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, 0, 0, Math.max(0, ime.bottom - bars.bottom));
            threadView.post(() -> scrollToBottom());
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
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.length() > 0) {
                    viewModel.onUserTyping();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        view.findViewById(R.id.btn_chat_send).setOnClickListener(v -> sendMessage());
        view.findViewById(R.id.btn_chat_attach).setOnClickListener(v -> imagePicker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));

        observeViewModel();
    }

    @Override
    public void onStart() {
        super.onStart();
        viewModel.setVisible(true);
    }

    @Override
    public void onStop() {
        super.onStop();
        viewModel.setVisible(false);
    }

    @Override
    public void onDestroyView() {
        callTickHandler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    private void observeViewModel() {
        viewModel.getRows().observe(getViewLifecycleOwner(), this::showRows);
        viewModel.getBlockStatus().observe(getViewLifecycleOwner(), status -> {
            blockStatus = status;
            applyBlockedState();
            applyFriendState();
            if ("BLOCKED_BY_ME".equals(status) && expectBlockToast) {
                expectBlockToast = false;
                Toast.makeText(requireContext(), getString(R.string.chat_block_done, conversationName), Toast.LENGTH_SHORT).show();
            } else if ("NONE".equals(status) && expectUnblockToast) {
                expectUnblockToast = false;
                Toast.makeText(requireContext(), getString(R.string.chat_unblock_done, conversationName), Toast.LENGTH_SHORT).show();
            }
        });
        viewModel.getPeerOnline().observe(getViewLifecycleOwner(), online -> {
            peerOnline = Boolean.TRUE.equals(online);
            applyPeerOnline();
        });
        viewModel.getFriendStatus().observe(getViewLifecycleOwner(), status -> {
            friendStatus = status;
            applyFriendState();
        });
        viewModel.getToast().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Hiện các dòng mới: lần đầu và khi mình gửi thì cuộn xuống đáy; đang ở gần đáy thì bám đáy; vừa tải tin cũ thì giữ nguyên vị trí. */
    private void showRows(List<ChatMessage> rows) {
        dropRemindersOfCancelledAppointments(rows);
        boolean nearBottom = adapter.getItemCount() == 0 || layoutManager.findLastVisibleItemPosition() >= adapter.getItemCount() - 2;
        ChatMessage last = rows.isEmpty() ? null : rows.get(rows.size() - 1);
        boolean mineJustSent = last != null && last.kind == ChatMessage.Kind.OUTGOING && last.status == ChatMessage.Status.SENDING;
        String anchor = anchorKey;
        anchorKey = null;
        boolean initial = firstLoad && !rows.isEmpty();
        if (initial) {
            firstLoad = false;
        }
        adapter.submitList(rows, () -> {
            if (anchor != null) {
                for (int i = 0; i < rows.size(); i++) {
                    if (anchor.equals(rows.get(i).key)) {
                        layoutManager.scrollToPositionWithOffset(i, 0);
                        return;
                    }
                }
            }
            if (initial || mineJustSent || nearBottom) {
                scrollToBottom();
            }
        });
    }

    @Nullable
    private String firstMessageKeyOnScreen() {
        int first = layoutManager.findFirstVisibleItemPosition();
        for (int i = Math.max(first, 0); i < adapter.getItemCount(); i++) {
            ChatMessage m = adapter.getCurrentList().get(i);
            if (m.kind == ChatMessage.Kind.INCOMING || m.kind == ChatMessage.Kind.OUTGOING) {
                return m.key;
            }
        }
        return null;
    }

    private void scrollToBottom() {
        if (adapter != null && adapter.getItemCount() > 0) {
            threadView.scrollToPosition(adapter.getItemCount() - 1);
        }
    }

    private void bindHeader(@NonNull View view) {
        Bundle args = requireArguments();
        conversationName = args.getString(ARG_NAME, DEFAULT_NAME);
        avatarUrl = args.getString(ARG_AVATAR_URL);
        conversationAvatarLetter = args.getString(ARG_AVATAR_LETTER);

        ((TextView) view.findViewById(R.id.tv_chat_name)).setText(conversationName);
        ChatAvatar.bind(view, avatarUrl, conversationName);

        view.findViewById(R.id.btn_chat_back).setOnClickListener(v -> {
            if (inCall) {
                openCallScreen();
            } else {
                NavHostFragment.findNavController(this).navigateUp();
            }
        });

        // Gọi video người đang trò chuyện. Đang có cuộc gọi thì nút này đưa quay lại màn gọi (cuộc gọi vẫn chạy khi thu nhỏ).
        // MainActivity tự mở màn gọi khi cuộc gọi bắt đầu, nên ở đây chỉ cần xin quyền camera, micro rồi bắt đầu.
        view.findViewById(R.id.btn_chat_call).setOnClickListener(v -> {
            CallController calls = CallController.get();
            if (calls.isActive()) {
                NavHostFragment.findNavController(this).navigate(R.id.action_chat_to_call);
                return;
            }
            if (friendStatus != null && !"FRIENDS".equals(friendStatus)) {
                Toast.makeText(requireContext(), R.string.chat_friend_call_needed, Toast.LENGTH_SHORT).show();
                return;
            }
            long conversationId = requireArguments().getLong(ARG_ID);
            long peerId = requireArguments().getLong(ARG_PEER_ID);
            ((MainActivity) requireActivity()).withCallPermissions(() -> calls.start(conversationId, peerId, conversationName, avatarUrl));
        });

        view.findViewById(R.id.btn_chat_more).setOnClickListener(v ->
                new ChatOptionsBottomSheetFragment()
                        .show(getChildFragmentManager(), ChatOptionsBottomSheetFragment.TAG));

        // "Online" ở đầu đoạn chat theo trạng thái server báo (xem observer getPeerOnline bên trên); chưa biết thì ẩn
        applyPeerOnline();

        // Đang gọi thì header đổi sang thẻ xanh, có đồng hồ "Đang trong phòng" (Figma 403:3175)
        inCall = false;   // header trong XML là header thường; trạng thái gọi do observer dưới đây áp lại
        CallController.get().state().observe(getViewLifecycleOwner(), this::applyCallState);
    }

    /**
     * Header đoạn chat theo cuộc gọi đang diễn ra - Figma 403:3173: nền xanh @ 70%, chỉ còn nút quay lại cuộc gọi + avatar + tên +
     * "Đang trong phòng MM:SS"; nút gọi và "..." ẩn đi. Cuộc gọi kết thúc (hoặc đang gọi người khác) thì trả lại header thường.
     */
    private void applyCallState(@Nullable CallState call) {
        View view = getView();
        if (view == null) {
            return;
        }
        boolean active = call != null
                && call.phase == CallState.Phase.CONNECTED
                && call.conversationId == requireArguments().getLong(ARG_ID);
        callState = active ? call : null;
        boolean changed = inCall != active;
        inCall = active;
        if (changed) {
            bindCallHeader(view);
        }
        if (active) {
            updateCallSubtitle();
        }
    }

    /** Đổi header giữa thường và đang gọi; đồng hồ trong phòng chạy mỗi giây khi đang gọi. */
    private void bindCallHeader(@NonNull View view) {
        view.findViewById(R.id.layout_chat_header)
                .setBackgroundResource(inCall ? R.drawable.bg_chat_header_call : R.drawable.bg_chat_header);
        view.findViewById(R.id.layout_chat_online).setVisibility(inCall || peerOnline ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.v_chat_online_dot_small).setVisibility(inCall ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.btn_chat_call).setVisibility(headerActionsVisible() ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_chat_more).setVisibility(headerActionsVisible() ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_chat_back).setContentDescription(
                getString(inCall ? R.string.chat_thread_back_to_call : R.string.chat_thread_back));
        ((TextView) view.findViewById(R.id.tv_chat_name))
                .setTextSize(TypedValue.COMPLEX_UNIT_SP, inCall ? 16 : 14);
        TextView subtitle = view.findViewById(R.id.tv_chat_subtitle);
        subtitle.setTextColor(requireContext().getColor(
                inCall ? R.color.chat_header_call_subtitle : R.color.chat_header_online));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, inCall ? 13 : 11);
        if (!inCall) {
            subtitle.setText(R.string.chat_thread_online);
        }
        callTickHandler.removeCallbacksAndMessages(null);
        if (inCall) {
            callTickHandler.post(callTick);
        } else {
            view.findViewById(R.id.v_chat_online_dot).setVisibility(peerOnline ? View.VISIBLE : View.GONE);
        }
    }

    /** Header thường: hiện "Online" và chấm xanh trên avatar khi người kia đang online, ẩn khi không. Đang gọi thì header gọi tự quản (bindCallHeader). */
    private void applyPeerOnline() {
        View view = getView();
        if (view == null || inCall) {
            return;
        }
        view.findViewById(R.id.layout_chat_online).setVisibility(peerOnline ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.v_chat_online_dot).setVisibility(peerOnline ? View.VISIBLE : View.GONE);
    }

    /** Nút gọi / "..." chỉ hiện ở header thường, và chỉ khi chưa chặn nhau. */
    private boolean headerActionsVisible() {
        return !inCall && "NONE".equals(blockStatus);
    }

    /** "Đang trong phòng MM:SS" tính từ lúc nhận cuộc gọi; chấm xanh trên avatar chỉ hiện khi người kia đã vào phòng. */
    private void updateCallSubtitle() {
        View view = getView();
        CallState call = callState;
        if (view == null || call == null) {
            return;
        }
        long elapsed = call.acceptedAtMillis > 0
                ? Math.max(0, (System.currentTimeMillis() - call.acceptedAtMillis) / 1000)
                : 0;
        ((TextView) view.findViewById(R.id.tv_chat_subtitle))
                .setText(getString(R.string.chat_thread_in_call, elapsed / 60, elapsed % 60));
        view.findViewById(R.id.v_chat_online_dot)
                .setVisibility(call.remoteJoined ? View.VISIBLE : View.GONE);
    }

    /** Quay về màn gọi: đang nằm ngay trên màn gọi (mở từ màn gọi) thì đóng màn này, còn không thì mở màn gọi lên. */
    private void openCallScreen() {
        NavController nav = NavHostFragment.findNavController(this);
        NavBackStackEntry previous = nav.getPreviousBackStackEntry();
        if (previous != null && previous.getDestination().getId() == R.id.callFragment) {
            nav.navigateUp();
        } else {
            nav.navigate(R.id.callFragment);
        }
    }

    /** Nhận hành động từ bottom sheet "..." và mở dialog/màn hình tương ứng. */
    private void bindOptions() {
        getChildFragmentManager().setFragmentResultListener(
                ChatOptionsBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> handleOption(
                        bundle.getString(ChatOptionsBottomSheetFragment.RESULT_ACTION)));

        // Dialog "Chặn" báo lại: gọi API chặn; trạng thái chuyển sang bị chặn khi server xác nhận.
        getChildFragmentManager().setFragmentResultListener(
                BlockUserDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    expectBlockToast = true;
                    viewModel.block();
                });

        // Bảng thao tác của một tin (giữ lâu tin của mình): "Sửa" mở hộp sửa, "Thu hồi" mở hộp xác nhận.
        getChildFragmentManager().setFragmentResultListener(
                MessageActionsBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    long messageId = bundle.getLong(MessageActionsBottomSheetFragment.RESULT_MESSAGE_ID);
                    if (MessageActionsBottomSheetFragment.ACTION_EDIT.equals(bundle.getString(MessageActionsBottomSheetFragment.RESULT_ACTION))) {
                        EditMessageDialogFragment
                                .newInstance(messageId, bundle.getString(MessageActionsBottomSheetFragment.RESULT_TEXT, ""))
                                .show(getChildFragmentManager(), EditMessageDialogFragment.TAG);
                    } else {
                        DeleteMessageDialogFragment
                                .newInstance(messageId)
                                .show(getChildFragmentManager(), DeleteMessageDialogFragment.TAG);
                    }
                });
        getChildFragmentManager().setFragmentResultListener(
                EditMessageDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> viewModel.editMessage(
                        bundle.getLong(EditMessageDialogFragment.RESULT_MESSAGE_ID),
                        bundle.getString(EditMessageDialogFragment.RESULT_TEXT, "")));
        getChildFragmentManager().setFragmentResultListener(
                DeleteMessageDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> viewModel.deleteMessage(bundle.getLong(DeleteMessageDialogFragment.RESULT_MESSAGE_ID)));

        // Đặt lịch xong: gửi thẻ lịch hẹn vào đoạn chat (server lưu như một tin chữ). Dùng `this` thay vì
        // viewLifecycleOwner vì kết quả được đặt lúc màn Hẹn lịch đóng lại, khi view của đoạn chat đang bị hủy.
        getParentFragmentManager().setFragmentResultListener(
                SchedulePracticeFragment.REQUEST_KEY,
                this,
                (requestKey, bundle) -> onAppointmentBooked(
                        bundle.getLong(SchedulePracticeFragment.RESULT_APPOINTMENT_MILLIS)));
    }

    /** Khối "đã chặn" ở đáy đoạn chat - Figma 337:1616. */
    private void bindFriendBar(@NonNull View view) {
        view.findViewById(R.id.btn_chat_friend_primary).setOnClickListener(v -> {
            if ("REQUEST_RECEIVED".equals(friendStatus)) {
                viewModel.acceptFriend();
            } else {
                viewModel.sendFriendRequest();
            }
        });
        view.findViewById(R.id.btn_chat_friend_decline).setOnClickListener(v -> viewModel.declineFriend());
    }

    /**
     * Thanh kết bạn dưới header theo friendStatus: NONE hiện nút Kết bạn, REQUEST_SENT hiện "đã gửi lời mời", REQUEST_RECEIVED hiện Chấp nhận / Từ chối,
     * FRIENDS (hoặc chưa tải xong, hoặc đang chặn nhau) thì ẩn. Chưa là bạn thì nút gọi làm mờ (bấm vào chỉ báo cần kết bạn).
     */
    private void applyFriendState() {
        View view = getView();
        if (view == null) {
            return;
        }
        boolean blocked = !"NONE".equals(blockStatus);
        boolean show = friendStatus != null && !"FRIENDS".equals(friendStatus) && !blocked;
        view.findViewById(R.id.layout_chat_friend).setVisibility(show ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.btn_chat_call).setAlpha(friendStatus == null || "FRIENDS".equals(friendStatus) ? 1f : 0.4f);
        if (!show) {
            return;
        }
        TextView text = view.findViewById(R.id.tv_chat_friend_text);
        TextView primary = view.findViewById(R.id.btn_chat_friend_primary);
        View decline = view.findViewById(R.id.btn_chat_friend_decline);
        switch (friendStatus) {
            case "REQUEST_SENT":
                text.setText(getString(R.string.chat_friend_sent, conversationName));
                primary.setVisibility(View.GONE);
                decline.setVisibility(View.GONE);
                break;
            case "REQUEST_RECEIVED":
                text.setText(getString(R.string.chat_friend_received, conversationName));
                primary.setText(R.string.chat_friend_accept);
                primary.setVisibility(View.VISIBLE);
                decline.setVisibility(View.VISIBLE);
                break;
            default:
                text.setText(getString(R.string.chat_friend_none, conversationName));
                primary.setText(R.string.chat_friend_add);
                primary.setVisibility(View.VISIBLE);
                decline.setVisibility(View.GONE);
                break;
        }
    }

    private void bindBlockedPanel(@NonNull View view) {
        view.findViewById(R.id.btn_chat_unblock).setOnClickListener(v -> {
            expectUnblockToast = true;
            viewModel.unblock();
        });

        view.findViewById(R.id.btn_chat_blocked_cancel).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());
    }

    /** Cập nhật header, ô nhập và khối đáy theo trạng thái chặn (NONE, BLOCKED_BY_ME, BLOCKED_ME). */
    private void applyBlockedState() {
        View view = getView();
        if (view == null) {
            return;
        }
        boolean blocked = !"NONE".equals(blockStatus);
        boolean byMe = "BLOCKED_BY_ME".equals(blockStatus);
        int headerActionVisibility = blocked || inCall ? View.GONE : View.VISIBLE;

        view.findViewById(R.id.layout_chat_blocked)
                .setVisibility(blocked ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.layout_chat_input)
                .setVisibility(blocked ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.btn_chat_call).setVisibility(headerActionVisibility);
        view.findViewById(R.id.btn_chat_more).setVisibility(headerActionVisibility);

        ((TextView) view.findViewById(R.id.tv_chat_blocked_title)).setText(byMe
                ? getString(R.string.chat_blocked_title, conversationName)
                : getString(R.string.chat_blocked_me_title));
        view.findViewById(R.id.btn_chat_unblock).setVisibility(byMe ? View.VISIBLE : View.GONE);

        if (blocked) {
            input.clearFocus();
            InputMethodManager imm = (InputMethodManager)
                    requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // mở đoạn chat là đã thấy tin của cuộc này: gỡ thông báo tin nhắn trên thanh trạng thái (thông báo kết bạn chỉ gỡ khi đã trả lời lời mời)
        com.example.pairup.push.PushNotifier.cancelMessages(requireContext(), requireArguments().getLong(ARG_ID));
    }

    private void handleOption(@Nullable String action) {
        if (action == null) {
            return;
        }
        switch (action) {
            case ChatOptionsBottomSheetFragment.ACTION_CANCEL_PRACTICE:
                CancelPracticeDialogFragment
                        .newInstance(conversationName, 0, conversationAvatarLetter)
                        .show(getChildFragmentManager(), CancelPracticeDialogFragment.TAG);
                break;
            case ChatOptionsBottomSheetFragment.ACTION_BLOCK:
                BlockUserDialogFragment
                        .newInstance(conversationName, 0, conversationAvatarLetter)
                        .show(getChildFragmentManager(), BlockUserDialogFragment.TAG);
                break;
            case ChatOptionsBottomSheetFragment.ACTION_REPORT:
                // Dùng lại sheet Báo cáo của cuộc gọi: báo cáo theo cuộc trò chuyện, nên admin và AI xét đúng đoạn chat này.
                ReportUserBottomSheetFragment
                        .newInstance(conversationName, requireArguments().getLong(ARG_ID))
                        .show(getChildFragmentManager(), ReportUserBottomSheetFragment.TAG);
                break;
            case ChatOptionsBottomSheetFragment.ACTION_SCHEDULE:
                Bundle schedule = new Bundle();
                schedule.putString(SchedulePracticeFragment.ARG_PEER_NAME, conversationName);     // để thông báo nhắc ghi tên người luyện cùng
                NavHostFragment.findNavController(this)
                        .navigate(R.id.action_chat_to_schedule, schedule);
                break;
            default:
                break;
        }
    }

    /**
     * Giữ lâu một tin của mình: mở bảng thao tác. "Sửa" chỉ hiện với tin chữ còn trong 15 phút ({@link MessageRules#canEdit}); "Thu hồi" luôn có (tin chữ hay ảnh).
     * Server vẫn kiểm tra lại, nên nếu đồng hồ máy lệch mà bấm quá hạn thì chỉ nhận một thông báo lỗi, tin giữ nguyên.
     */
    private void showMessageActions(@NonNull ChatMessage message) {
        boolean canEdit = MessageRules.canEdit(message.mine, message.isImage, message.deleted, message.serverId, false,
                message.createdAtMillis, System.currentTimeMillis());
        MessageActionsBottomSheetFragment
                .newInstance(message.serverId, message.text == null ? "" : message.text, canEdit)
                .show(getChildFragmentManager(), MessageActionsBottomSheetFragment.TAG);
    }

    /**
     * Chạm vào ảnh của một tin: mở màn xem ảnh toàn màn hình. Tin đang gửi (chưa có ảnh trên
     * server) dùng ảnh vừa chọn trên máy nên vẫn xem được ngay.
     */
    private void openImagePreview(@NonNull ChatMessage message) {
        if (message.imageUrl == null && message.localImage == null) {
            return;
        }
        ImagePreviewDialogFragment.newInstance(message.imageUrl, message.localImage)
                .show(getParentFragmentManager(), ImagePreviewDialogFragment.TAG);
    }

    private void sendMessage() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        viewModel.send(text);
        input.setText("");
    }

    /** Hủy lịch: bỏ báo thức trên máy rồi gửi tin báo hủy để cả hai bên cùng thấy. */
    private void cancelAppointment(long atMillis) {
        ReminderScheduler.cancelAppointment(requireContext(), atMillis);
        viewModel.sendAppointmentCancelled(atMillis);
        Toast.makeText(requireContext(), R.string.chat_appointment_cancelled_toast, Toast.LENGTH_SHORT).show();
    }

    /** Bấm "Nhắc tôi" trên thẻ lịch hẹn của người kia: đặt nhắc trước 10 phút trên máy này, bấm lại thì gỡ. */
    private void toggleReminder(long atMillis) {
        if (ReminderScheduler.hasAppointment(requireContext(), atMillis)) {
            ReminderScheduler.cancelAppointment(requireContext(), atMillis);
            Toast.makeText(requireContext(), R.string.chat_appointment_reminder_off_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ReminderScheduler.addAppointment(requireContext(), atMillis, conversationName, true)) {
            Toast.makeText(requireContext(), R.string.schedule_past, Toast.LENGTH_SHORT).show();
        } else if (!ReminderScheduler.canNotify(requireContext())) {
            Toast.makeText(requireContext(), R.string.reminder_need_permission, Toast.LENGTH_LONG).show();     // đã đặt nhưng máy đang chặn thông báo của app
        } else {
            Toast.makeText(requireContext(), R.string.chat_appointment_reminder_on_toast, Toast.LENGTH_SHORT).show();
        }
    }

    /** Người kia hủy lịch hẹn mà máy này đã đặt nhắc cho lịch đó thì gỡ nhắc (không thì tới giờ vẫn đổ chuông cho buổi đã hủy). */
    private void dropRemindersOfCancelledAppointments(List<ChatMessage> rows) {
        for (ChatMessage m : rows) {
            if (m.appointmentAtMillis > 0
                    && ChatAppointment.shouldDropReminder(m.mine, m.appointmentCancelled, m.appointmentAtMillis,
                    ReminderScheduler.hasAppointment(requireContext(), m.appointmentAtMillis))) {
                ReminderScheduler.cancelAppointment(requireContext(), m.appointmentAtMillis);
            }
        }
    }

    /** Mở lại màn Hẹn lịch với ngày/giờ của lịch đang có để người dùng chọn lại. */
    private void changeAppointment(long atMillis) {
        changingAppointmentMillis = atMillis;
        Bundle args = new Bundle();
        args.putString(SchedulePracticeFragment.ARG_PEER_NAME, conversationName);
        args.putLong(SchedulePracticeFragment.ARG_APPOINTMENT_MILLIS, atMillis);
        NavHostFragment.findNavController(this)
                .navigate(R.id.action_chat_to_schedule, args);
    }

    /**
     * Đặt lịch xong: nếu đang sửa một lịch cũ thì hủy lịch cũ (báo thức + tin báo hủy) trước,
     * rồi gửi thẻ lịch hẹn mới để cả hai bên cùng thấy.
     */
    private void onAppointmentBooked(long atMillis) {
        if (changingAppointmentMillis > 0 && changingAppointmentMillis != atMillis) {
            ReminderScheduler.cancelAppointment(requireContext(), changingAppointmentMillis);
            viewModel.sendAppointmentCancelled(changingAppointmentMillis);
        }
        changingAppointmentMillis = 0;
        viewModel.sendAppointment(atMillis);
    }
}
