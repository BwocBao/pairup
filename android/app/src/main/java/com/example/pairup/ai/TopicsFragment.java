package com.example.pairup.ai;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AiScenario;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Màn "Tất cả chủ đề": tìm theo từ khóa, lọc theo trình độ và mục tiêu, sắp xếp; chạm một chủ đề để mở chi tiết rồi luyện.
 *
 * <p>Tải toàn bộ danh mục một lần ({@code GET /api/ai/scenarios}, server trả tối đa 50) rồi lọc trên máy bằng {@link TopicBrowser}.
 * Bộ lọc nằm trong trường của fragment nên còn nguyên khi quay lại từ màn chi tiết.</p>
 */
public class TopicsFragment extends Fragment {

    private static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1", "C2"};
    private static final String[] GOALS = {"DAILY", "TRAVEL", "WORK", "EXAM", "FUN"};

    private final List<AiScenario> all = new ArrayList<>();
    private boolean loaded;
    private String query = "";
    private String level;
    private String goal;
    private TopicBrowser.Sort sort = TopicBrowser.Sort.EASY_FIRST;

    private TopicListAdapter adapter;
    private TextView tvCount;
    private TextView tvEmpty;
    private TextView btnSort;

    public TopicsFragment() {
        super(R.layout.fragment_topics);
    }

    @StringRes
    static int goalLabel(@Nullable String code) {
        if (code == null) {
            return 0;
        }
        switch (code) {
            case "DAILY":
                return R.string.register_goal_daily;
            case "TRAVEL":
                return R.string.register_goal_travel;
            case "WORK":
                return R.string.register_goal_work;
            case "EXAM":
                return R.string.register_goal_exam;
            case "FUN":
                return R.string.register_goal_entertainment;
            default:
                return 0;
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvCount = view.findViewById(R.id.tv_topics_count);
        tvEmpty = view.findViewById(R.id.tv_topics_empty);
        btnSort = view.findViewById(R.id.btn_topics_sort);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());

        adapter = new TopicListAdapter(this::open);
        RecyclerView list = view.findViewById(R.id.rv_topics);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);

        EditText search = view.findViewById(R.id.et_topics_search);
        search.setText(query);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString();
                render();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        LinearLayout levelChips = view.findViewById(R.id.ll_level_chips);
        addChips(levelChips, LEVELS, null, level, value -> level = value);
        LinearLayout goalChips = view.findViewById(R.id.ll_goal_chips);
        addChips(goalChips, GOALS, TopicsFragment::goalLabel, goal, value -> goal = value);

        btnSort.setOnClickListener(this::showSortMenu);
        tvEmpty.setOnClickListener(v -> {
            if (!loaded) {
                load();
            }
        });

        render();
        load();
    }

    private interface Labeler {
        @StringRes
        int label(String code);
    }

    /** Hàng chip chọn một: chip đầu là "Tất cả" (giá trị null), các chip sau theo {@code codes}. */
    private void addChips(LinearLayout row, String[] codes, @Nullable Labeler labeler, @Nullable String selected, Consumer<String> onPick) {
        row.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = -1; i < codes.length; i++) {
            String code = i < 0 ? null : codes[i];
            TextView chip = (TextView) inflater.inflate(R.layout.item_topic_chip, row, false);
            if (code == null) {
                chip.setText(R.string.topics_all);
            } else if (labeler == null) {
                chip.setText(code);
            } else {
                chip.setText(labeler.label(code));
            }
            chip.setSelected(code == null ? selected == null : code.equals(selected));
            chip.setOnClickListener(v -> {
                for (int c = 0; c < row.getChildCount(); c++) {
                    row.getChildAt(c).setSelected(row.getChildAt(c) == v);
                }
                onPick.accept(code);
                render();
            });
            row.addView(chip);
        }
    }

    private void showSortMenu(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        for (TopicBrowser.Sort option : TopicBrowser.Sort.values()) {
            menu.getMenu().add(Menu.NONE, option.ordinal(), option.ordinal(), sortLabel(option));
        }
        menu.setOnMenuItemClickListener(item -> {
            sort = TopicBrowser.Sort.values()[item.getItemId()];
            render();
            return true;
        });
        menu.show();
    }

    @StringRes
    private static int sortLabel(TopicBrowser.Sort option) {
        switch (option) {
            case HARD_FIRST:
                return R.string.topics_sort_hard;
            case NAME:
                return R.string.topics_sort_name;
            case SHORT_FIRST:
                return R.string.topics_sort_short;
            case EASY_FIRST:
            default:
                return R.string.topics_sort_easy;
        }
    }

    private void load() {
        if (!loaded) {
            tvEmpty.setText(R.string.topics_loading);
        }
        new AiRepository().searchScenarios(null, null, new AuthRepository.Callback<List<AiScenario>>() {
            @Override
            public void onSuccess(List<AiScenario> data) {
                AiScenarios.remember(data);
                all.clear();
                if (data != null) {
                    all.addAll(data);
                }
                loaded = true;
                if (getView() != null) {
                    render();
                }
            }

            @Override
            public void onError(String message) {
                if (getView() != null && !loaded) {
                    tvEmpty.setText(getString(R.string.topics_error, message));
                    tvEmpty.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void render() {
        btnSort.setText(getString(R.string.topics_sort_button, getString(sortLabel(sort))));
        if (!loaded) {
            tvCount.setText("");
            return;
        }
        List<AiScenario> shown = TopicBrowser.apply(all, query, level, goal, sort);
        adapter.submit(shown);
        tvCount.setText(getString(R.string.topics_count, shown.size()));
        tvEmpty.setText(R.string.topics_empty);
        tvEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void open(@NonNull AiScenario scenario) {
        Bundle args = new Bundle();
        args.putString(TopicDetailFragment.ARG_TOPIC_ID, scenario.id);
        NavHostFragment.findNavController(this).navigate(R.id.action_topics_to_practice_topic, args);
    }
}
