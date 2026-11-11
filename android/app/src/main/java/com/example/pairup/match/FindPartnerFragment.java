package com.example.pairup.match;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Màn Luyện với người - Figma 376:3710.
 *
 * <p>Chỉ dựng giao diện: chọn độ lệch trình độ (một lựa chọn) và chủ đề muốn nói (nhiều lựa chọn),
 * bấm "Tìm bạn luyện" để sang màn đang tìm. Chưa gọi API ghép cặp.
 */
public class FindPartnerFragment extends Fragment {

    /** Trình độ hiện tại - tạm cố định cho phần giao diện. */
    private static final String LEVEL = "B1";
    private static final String LEVEL_NEXT = "B2";

    private final Map<Integer, String> rangeChips = new LinkedHashMap<>();
    private final Map<Integer, String> topicChips = new LinkedHashMap<>();
    private final List<String> selectedTopics = new ArrayList<>();
    private String selectedRange;

    public FindPartnerFragment() {
        super(R.layout.fragment_find_partner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        ((TextView) view.findViewById(R.id.tv_level_title))
                .setText(getString(R.string.find_partner_level_title, LEVEL));
        ((TextView) view.findViewById(R.id.tv_level_subtitle))
                .setText(getString(R.string.find_partner_level_subtitle, LEVEL, LEVEL_NEXT));

        rangeChips.put(R.id.chip_range_same, getString(R.string.find_partner_range_same));
        rangeChips.put(R.id.chip_range_1, getString(R.string.find_partner_range_1));
        rangeChips.put(R.id.chip_range_2, getString(R.string.find_partner_range_2));
        if (selectedRange == null) {
            selectedRange = getString(R.string.find_partner_range_same);
        }
        for (Integer chipId : rangeChips.keySet()) {
            view.findViewById(chipId).setOnClickListener(v -> selectRange(view, chipId));
            if (rangeChips.get(chipId).equals(selectedRange)) {
                selectRange(view, chipId);
            }
        }

        topicChips.put(R.id.chip_topic_tech, getString(R.string.find_partner_topic_tech));
        topicChips.put(R.id.chip_topic_work, getString(R.string.find_partner_topic_work));
        topicChips.put(R.id.chip_topic_travel, getString(R.string.find_partner_topic_travel));
        topicChips.put(R.id.chip_topic_music, getString(R.string.find_partner_topic_music));
        topicChips.put(R.id.chip_topic_film, getString(R.string.find_partner_topic_film));
        topicChips.put(R.id.chip_topic_food, getString(R.string.find_partner_topic_food));
        for (Integer chipId : topicChips.keySet()) {
            view.findViewById(chipId).setOnClickListener(v -> toggleTopic(view, chipId));
            if (selectedTopics.contains(topicChips.get(chipId))) {
                view.findViewById(chipId)
                        .setBackgroundResource(R.drawable.bg_partner_topic_chip_selected);
            }
        }

        view.findViewById(R.id.btn_close).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        view.findViewById(R.id.btn_find).setOnClickListener(v -> openFindingScreen());
    }

    private void selectRange(View root, int chipId) {
        selectedRange = rangeChips.get(chipId);
        for (Integer id : rangeChips.keySet()) {
            root.findViewById(id).setBackgroundResource(id == chipId
                    ? R.drawable.bg_partner_level_chip_selected
                    : R.drawable.bg_partner_level_chip);
        }
    }

    private void toggleTopic(View root, int chipId) {
        String topic = topicChips.get(chipId);
        boolean selected = !selectedTopics.remove(topic);
        if (selected) {
            selectedTopics.add(topic);
        }
        root.findViewById(chipId).setBackgroundResource(selected
                ? R.drawable.bg_partner_topic_chip_selected
                : R.drawable.bg_partner_topic_chip);
    }

    private void openFindingScreen() {
        String topics = selectedTopics.isEmpty()
                ? getString(R.string.finding_partner_no_topic)
                : String.join(", ", selectedTopics);

        Bundle args = new Bundle();
        args.putString("level", LEVEL);
        args.putString("range", selectedRange);
        args.putString("topics", topics);

        NavHostFragment.findNavController(this)
                .navigate(R.id.action_findPartner_to_finding, args);
    }
}
