package com.example.pairup.history;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.network.ApiModels.MatchHistoryItem;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Màn Lịch sử luyện tập (Figma 309:1842 và 304:1235). Tab "Với người" là các buổi ghép ngẫu nhiên đã kết thúc (số thật từ server, tải thêm khi cuộn tới cuối, chạm một buổi
 * để mở đoạn chat với người đó). Tab "Với AI" chưa có dữ liệu cho tới khi có gia sư AI nên chỉ hiện dòng giải thích. Cuộc gọi với bạn bè không nằm ở đây.
 */
public class HistoryFragment extends Fragment {

    private boolean peopleTab = true;      // mặc định "Với người": đó là phần có dữ liệu thật

    private HistoryViewModel viewModel;
    private HistoryAdapter adapter;
    private View tabAi;
    private View tabPeople;
    private View stats;
    private RecyclerView list;
    private TextView tvEmpty;
    private View progress;
    private TextView tvSessions;
    private TextView tvMinutes;
    private TextView tvFriends;

    public HistoryFragment() {
        super(R.layout.fragment_history);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tabAi = view.findViewById(R.id.tab_ai);
        tabPeople = view.findViewById(R.id.tab_people);
        stats = view.findViewById(R.id.stats);
        list = view.findViewById(R.id.list);
        tvEmpty = view.findViewById(R.id.tv_empty);
        progress = view.findViewById(R.id.progress);
        tvSessions = view.findViewById(R.id.tv_stat_sessions);
        tvMinutes = view.findViewById(R.id.tv_stat_minutes);
        tvFriends = view.findViewById(R.id.tv_stat_friends);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        tabAi.setOnClickListener(v -> select(false));
        tabPeople.setOnClickListener(v -> select(true));

        adapter = new HistoryAdapter(this::openChat);
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        list.setLayoutManager(layoutManager);
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // cuộn tới gần cuối (còn 4 dòng) thì tải trang kế
                if (dy > 0 && layoutManager.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) {
                    viewModel.loadMore();
                }
            }
        });

        viewModel = new ViewModelProvider(this).get(HistoryViewModel.class);
        viewModel.getItems().observe(getViewLifecycleOwner(), items -> render());
        viewModel.getHasMore().observe(getViewLifecycleOwner(), more -> render());
        viewModel.getLoading().observe(getViewLifecycleOwner(), loading -> render());
        viewModel.getLoadedOnce().observe(getViewLifecycleOwner(), loaded -> render());
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
        render();
    }

    @Override
    public void onResume() {
        super.onResume();
        viewModel.refresh();            // vừa có buổi luyện kết thúc ở nơi khác
    }

    private void select(boolean people) {
        peopleTab = people;
        render();
    }

    private void render() {
        tabAi.setSelected(!peopleTab);
        tabPeople.setSelected(peopleTab);

        if (!peopleTab) {
            // "Với AI": chưa có gia sư AI nên không có gì để hiện, chỉ giải thích
            stats.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText(R.string.history_ai_empty);
            return;
        }

        stats.setVisibility(View.VISIBLE);
        List<MatchHistoryItem> items = viewModel.getItems().getValue();
        if (items == null) {
            return;
        }
        adapter.submit(HistoryRows.build(items, ZoneId.systemDefault(), LocalDate.now(ZoneId.systemDefault())));

        HistoryRows.Stats s = HistoryRows.stats(items);
        boolean more = Boolean.TRUE.equals(viewModel.getHasMore().getValue());
        tvSessions.setText(more ? getString(R.string.history_more_suffix, String.valueOf(s.sessions)) : String.valueOf(s.sessions));
        tvMinutes.setText(more ? getString(R.string.history_more_suffix, String.valueOf(s.minutes)) : String.valueOf(s.minutes));
        tvFriends.setText(more ? getString(R.string.history_more_suffix, String.valueOf(s.friends)) : String.valueOf(s.friends));

        boolean loading = Boolean.TRUE.equals(viewModel.getLoading().getValue());
        boolean loadedOnce = Boolean.TRUE.equals(viewModel.getLoadedOnce().getValue());
        boolean empty = items.isEmpty();
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        progress.setVisibility(loading && empty ? View.VISIBLE : View.GONE);
        tvEmpty.setVisibility(empty && loadedOnce && !loading ? View.VISIBLE : View.GONE);
        tvEmpty.setText(R.string.history_people_empty);
    }

    /** Chạm một buổi: mở đoạn chat với người đó (cuộc trò chuyện đã có từ lúc ghép). */
    private void openChat(@NonNull MatchHistoryItem item) {
        if (item.conversationId == null || item.peer == null) {
            return;
        }
        Bundle args = ChatFragment.argsFor(item.conversationId, item.peer.id, item.peer.displayName == null ? "" : item.peer.displayName,
                item.peer.avatarUrl, "NONE");
        NavHostFragment.findNavController(this).navigate(R.id.chatThreadFragment, args);
    }
}
