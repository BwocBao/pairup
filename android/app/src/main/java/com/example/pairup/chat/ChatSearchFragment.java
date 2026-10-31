package com.example.pairup.chat;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Màn Tìm chat - Figma 365:1937.
 *
 * <p>Mở từ ô tìm kiếm ở tab Tin nhắn. Lọc trên máy danh sách trò chuyện đã tải
 * theo tên người trò chuyện (bỏ dấu tiếng Việt khi so khớp). "Hủy" quay lại
 * danh sách trò chuyện ban đầu.</p>
 *
 * <p>Danh sách lấy từ {@code GET /api/conversations} qua {@link MessagesViewModel}; cuộc trò chuyện với người lạ chưa có tin nào bị server ẩn
 * nên cũng không tìm thấy ở đây.</p>
 */
public class ChatSearchFragment extends Fragment {

    private final List<ChatConversation> allConversations = new ArrayList<>();
    private String currentQuery = "";

    private ChatSearchAdapter adapter;
    private TextView resultCount;
    private TextView emptyView;
    private RecyclerView resultsView;

    public ChatSearchFragment() {
        super(R.layout.fragment_chat_search);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        resultsView = view.findViewById(R.id.rv_search_results);
        resultsView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new ChatSearchAdapter(conversation ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_chat_search_to_chat, ChatFragment.argsFor(conversation)));
        resultsView.setAdapter(adapter);

        resultCount = view.findViewById(R.id.tv_search_result_count);
        emptyView = view.findViewById(R.id.tv_search_empty);

        EditText search = view.findViewById(R.id.et_chat_search);
        search.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                applyFilter(text.toString());
            }
        });
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(v);
                v.clearFocus();
                return true;
            }
            return false;
        });

        view.findViewById(R.id.tv_search_cancel).setOnClickListener(v -> {
            hideKeyboard(search);
            NavHostFragment.findNavController(this).navigateUp();
        });

        // Mở màn là gõ được ngay.
        // danh sách thật từ server; đổi (tin mới...) thì lọc lại theo từ khóa đang gõ
        MessagesViewModel viewModel = new ViewModelProvider(this).get(MessagesViewModel.class);
        viewModel.getConversations().observe(getViewLifecycleOwner(), list -> {
            allConversations.clear();
            allConversations.addAll(list);
            applyFilter(currentQuery);
        });
        search.requestFocus();
        search.post(() -> {
            if (!isAdded()) {
                return;
            }
            InputMethodManager inputMethodManager =
                    (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (inputMethodManager != null) {
                inputMethodManager.showSoftInput(search, 0);
            }
        });
    }

    /** Lọc danh sách theo tên, không phân biệt hoa thường và dấu tiếng Việt. */
    private void applyFilter(@NonNull String rawQuery) {
        currentQuery = rawQuery;
        String query = normalize(rawQuery.trim());
        List<ChatConversation> filtered = new ArrayList<>();
        for (ChatConversation conversation : allConversations) {
            if (normalize(conversation.name).contains(query)) {
                filtered.add(conversation);
            }
        }

        adapter.submitList(filtered);
        resultCount.setText(getString(R.string.chat_search_result_count, filtered.size()));

        boolean empty = filtered.isEmpty();
        resultsView.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private static String normalize(@NonNull String text) {
        String noAccents = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return noAccents.toLowerCase(Locale.ROOT).replace('đ', 'd');
    }

    private void hideKeyboard(@NonNull View view) {
        InputMethodManager inputMethodManager =
                (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    /** TextWatcher rút gọn: màn này chỉ cần lắng nghe nội dung thay đổi. */
    private abstract static class SimpleTextWatcher implements TextWatcher {

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    }
}
