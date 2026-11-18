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
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.network.ApiModels.MatchHistoryItem;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Màn Lịch sử luyện tập (Figma 309:1842 và 304:1235). Tab "Với người" là các buổi ghép ngẫu nhiên đã kết thúc (số thật từ server, tải thêm khi cuộn tới cuối, chạm một buổi
 * để mở đoạn chat với người đó). Tab "Với AI" là các buổi với gia sư AI (cũng tải thêm khi cuộn), chạm một buổi để xem lại hội thoại. Cuộc gọi với bạn bè không nằm ở đây.
 */
public class HistoryFragment extends Fragment {

    private boolean peopleTab = true;      // mặc định "Với người"

    private HistoryViewModel viewModel;
    private AiHistoryViewModel aiViewModel;
    private HistoryAdapter adapter;
    private AiHistoryAdapter aiAdapter;
    private TextView tvThirdLabel;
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
        tvThirdLabel = view.findViewById(R.id.tv_stat_third_label);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        tabAi.setOnClickListener(v -> select(false));
        tabPeople.setOnClickListener(v -> select(true));

        adapter = new HistoryAdapter(this::openChat);
        aiAdapter = new AiHistoryAdapter(this::openAiSession);
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        list.setLayoutManager(layoutManager);
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // cuộn tới gần cuối (còn 4 dòng) thì tải trang kế của tab đang xem
                if (dy > 0 && layoutManager.findLastVisibleItemPosition() >= list.getAdapter().getItemCount() - 4) {
                    if (peopleTab) {
                        viewModel.loadMore();
                    } else {
                        aiViewModel.loadMore();
                    }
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

        aiViewModel = new ViewModelProvider(this).get(AiHistoryViewModel.class);
        aiViewModel.getItems().observe(getViewLifecycleOwner(), items -> render());
        aiViewModel.getHasMore().observe(getViewLifecycleOwner(), more -> render());
        aiViewModel.getLoading().observe(getViewLifecycleOwner(), loading -> render());
        aiViewModel.getLoadedOnce().observe(getViewLifecycleOwner(), loaded -> render());
        aiViewModel.getError().observe(getViewLifecycleOwner(), event -> {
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
        aiViewModel.refresh();          // vừa luyện hoặc xóa một buổi với gia sư AI
    }

    private void select(boolean people) {
        peopleTab = people;
        render();
    }

    private void render() {
        tabAi.setSelected(!peopleTab);
        tabPeople.setSelected(peopleTab);

        if (!peopleTab) {
            renderAi();
            return;
        }
        if (list.getAdapter() != adapter) {
            list.setAdapter(adapter);
        }
        tvThirdLabel.setText(R.string.history_stat_friends);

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

    /** Tab "Với AI": các buổi với gia sư AI, thống kê (buổi, phút nói, lượt nói), chạm một buổi để xem lại. */
    private void renderAi() {
        if (list.getAdapter() != aiAdapter) {
            list.setAdapter(aiAdapter);
        }
        tvThirdLabel.setText(R.string.history_stat_turns);
        stats.setVisibility(View.VISIBLE);
        List<AiSession> items = aiViewModel.getItems().getValue();
        if (items == null) {
            return;
        }
        aiAdapter.submit(AiHistoryRows.build(items, ZoneId.systemDefault(), LocalDate.now(ZoneId.systemDefault())));

        AiHistoryRows.Stats s = AiHistoryRows.stats(items);
        boolean more = Boolean.TRUE.equals(aiViewModel.getHasMore().getValue());
        tvSessions.setText(more ? getString(R.string.history_more_suffix, String.valueOf(s.sessions)) : String.valueOf(s.sessions));
        tvMinutes.setText(more ? getString(R.string.history_more_suffix, String.valueOf(s.minutes)) : String.valueOf(s.minutes));
        tvFriends.setText(more ? getString(R.string.history_more_suffix, String.valueOf(s.turns)) : String.valueOf(s.turns));

        boolean loading = Boolean.TRUE.equals(aiViewModel.getLoading().getValue());
        boolean loadedOnce = Boolean.TRUE.equals(aiViewModel.getLoadedOnce().getValue());
        boolean empty = items.isEmpty();
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        progress.setVisibility(loading && empty ? View.VISIBLE : View.GONE);
        tvEmpty.setVisibility(empty && loadedOnce && !loading ? View.VISIBLE : View.GONE);
        tvEmpty.setText(R.string.history_ai_empty);
    }

    /** Chạm một buổi với AI: mở màn xem lại hội thoại. */
    private void openAiSession(@NonNull AiSession session) {
        if (session.id == null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(com.example.pairup.ai.AiSessionDetailFragment.ARG_SESSION_ID, session.id);
        NavHostFragment.findNavController(this).navigate(R.id.action_history_to_ai_detail, args);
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
