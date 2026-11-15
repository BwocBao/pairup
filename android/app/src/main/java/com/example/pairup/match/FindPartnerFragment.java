package com.example.pairup.match;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.MatchRepository;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.main.MainActivity;
import com.example.pairup.network.ApiModels.MatchPreferences;
import com.example.pairup.network.ApiModels.MatchTopic;
import com.example.pairup.network.ApiModels.User;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Màn Luyện với người - Figma 376:3710: chọn trình độ chấp nhận ("Cùng bậc / Thấp hơn / Cao hơn", chọn nhiều, ít nhất một) và chủ đề muốn nói (nhiều lựa chọn), bấm "Tìm bạn luyện" để vào hàng đợi.
 *
 * <p>Nối với backend: trình độ của mình lấy từ hồ sơ ({@code GET /api/users/me}), bộ lọc đã lưu lấy từ {@code GET /api/match/preferences} và lưu lại bằng
 * {@code PUT /api/match/preferences} trước khi tìm. Bấm tìm: lưu bộ lọc, xin quyền camera và micro, rồi {@link MatchController#join} và sang màn đang tìm. Đã có buổi hoặc đang tìm
 * (ví dụ vừa thu nhỏ phòng rồi bấm "+") thì đi thẳng tới màn tương ứng thay vì hiện bộ lọc.</p>
 *
 * <p>Hai điều cần biết về cách quy đổi sang server: (1) server ghép theo BẬC (A, B, C), ba nút trình độ khớp một-một với ba cờ matchSame, matchLower, matchHigher (xem {@link MatchRange});
 * (2) chip chủ đề KHÔNG cố định: danh sách do admin quản lý trên web admin nên màn tải {@code GET /api/topics} mỗi lần mở và tự vẽ chip theo đúng thứ tự trả về (tên từ server).
 * Tối đa {@link TopicSelection#MAX} chủ đề mỗi lần chọn. Chưa tải được danh sách thì vẫn tìm được và KHÔNG gửi chủ đề (giữ nguyên bộ lọc chủ đề đã lưu).</p>
 */
public class FindPartnerFragment extends Fragment {

    private final MatchRepository matches = new MatchRepository();
    private final ProfileRepository profile = new ProfileRepository();

    /** Ba chip trình độ theo thứ tự: cùng bậc, thấp hơn, cao hơn (chỉ số khớp với {@link #rangeOn}). */
    private final int[] rangeChips = {R.id.chip_range_same, R.id.chip_range_lower, R.id.chip_range_higher};
    /** Cờ đang bật của ba chip trên; mặc định chỉ cùng bậc (giống mặc định của server). */
    private final boolean[] rangeOn = {true, false, false};
    /** Chủ đề server trả về, theo thứ tự hiển thị; null khi chưa tải được. */
    @Nullable
    private List<MatchTopic> topics;
    /** Mã chủ đề -> chip đã vẽ, theo thứ tự hiển thị. */
    private final Map<String, View> topicChips = new LinkedHashMap<>();
    private final TopicSelection selection = new TopicSelection();
    /** Chủ đề trong bộ lọc đã lưu trên server; null khi chưa tải xong. Chỉ áp dụng khi CẢ HAI (danh sách chủ đề và bộ lọc đã lưu) về đủ. */
    @Nullable
    private List<String> savedTopics;
    /** Đã đặt lựa chọn chủ đề theo bộ lọc đã lưu chưa (chỉ làm một lần để không đè lên lựa chọn người dùng vừa bấm). */
    private boolean selectionRestored;
    /** Trình độ của mình ("B1"); null khi chưa tải xong. */
    @Nullable
    private String level;

    public FindPartnerFragment() {
        super(R.layout.fragment_find_partner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Đang trong buổi hoặc đang tìm (ví dụ thu nhỏ rồi bấm "+" lại): đi thẳng tới màn đó, không hiện bộ lọc
        MatchState current = MatchController.get().state().getValue();
        if (current != null) {
            if (current.phase == MatchState.Phase.MATCHED) {
                MatchNavigation.route(NavHostFragment.findNavController(this), current, false);
                return;
            }
            if (current.phase == MatchState.Phase.SEARCHING) {
                // không có tóm tắt (bộ lọc đang áp dụng chưa tải): màn đang tìm tự ẩn dòng tóm tắt khi thiếu tham số
                NavHostFragment.findNavController(this).navigate(R.id.action_findPartner_to_finding, new Bundle());
                return;
            }
        }

        for (int i = 0; i < rangeChips.length; i++) {
            final int index = i;
            view.findViewById(rangeChips[i]).setOnClickListener(v -> toggleRange(view, index));
        }
        paintRange(view);

        view.findViewById(R.id.tv_topics_status).setOnClickListener(v -> {
            if (topics == null) {
                loadTopics(view);       // chạm dòng báo lỗi để thử lại
            }
        });

        view.findViewById(R.id.btn_close).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        view.findViewById(R.id.btn_find).setOnClickListener(v -> onFind(view));

        showLevel(view);
        loadLevel(view);
        loadTopics(view);
        loadPreferences(view);
    }

    // ------------------------------------------------------------------ dữ liệu từ server

    /** Trình độ của mình lấy từ hồ sơ; lỗi thì giữ dấu "…" (vẫn tìm được, server dùng trình độ trong hồ sơ). */
    private void loadLevel(@NonNull View view) {
        profile.me(new AuthRepository.Callback<User>() {
            @Override
            public void onSuccess(User user) {
                if (!isAdded()) {
                    return;
                }
                level = user.level;
                showLevel(view);
            }

            @Override
            public void onError(String message) {
            }
        });
    }

    /** Bộ lọc đã lưu: chọn lại trình độ và chủ đề như lần trước. */
    private void loadPreferences(@NonNull View view) {
        matches.preferences(new AuthRepository.Callback<MatchPreferences>() {
            @Override
            public void onSuccess(MatchPreferences prefs) {
                if (!isAdded()) {
                    return;
                }
                rangeOn[0] = prefs.matchSame;
                rangeOn[1] = prefs.matchLower;
                rangeOn[2] = prefs.matchHigher;
                if (rangeFlags().isNone()) {
                    rangeOn[0] = true;      // server luôn có ít nhất một cờ; phòng dữ liệu lạ
                }
                paintRange(view);
                savedTopics = prefs.topics == null ? new ArrayList<>() : prefs.topics;
                restoreSelection(view);
            }

            @Override
            public void onError(String message) {
                // chưa tải được bộ lọc cũ: dùng lựa chọn mặc định (không chủ đề), người dùng chọn lại được
                savedTopics = new ArrayList<>();
                restoreSelection(view);
            }
        });
    }

    /** Danh sách chủ đề đang hiện do admin quản lý: tự vẽ chip theo thứ tự server trả về; lỗi thì có dòng báo, chạm để thử lại. */
    private void loadTopics(@NonNull View view) {
        TextView status = view.findViewById(R.id.tv_topics_status);
        status.setText(R.string.find_partner_topics_loading);
        status.setVisibility(View.VISIBLE);
        matches.topics(new AuthRepository.Callback<List<MatchTopic>>() {
            @Override
            public void onSuccess(List<MatchTopic> data) {
                if (!isAdded()) {
                    return;
                }
                topics = data == null ? new ArrayList<>() : data;
                MatchTopicNames.remember(requireContext(), topics);   // phòng và màn kết thúc tra tên chủ đề từ đây
                renderTopics(view);
                restoreSelection(view);
            }

            @Override
            public void onError(String message) {
                if (isAdded() && topics == null) {
                    status.setText(R.string.find_partner_topics_error);
                    status.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    /** Vẽ lại các chip chủ đề từ {@link #topics}; chủ đề đã chọn mà vừa biến mất (admin ẩn) thì bỏ khỏi lựa chọn. */
    private void renderTopics(@NonNull View view) {
        ViewGroup group = view.findViewById(R.id.group_topics);
        group.removeAllViews();
        topicChips.clear();
        List<MatchTopic> list = topics == null ? new ArrayList<>() : topics;
        List<String> codes = new ArrayList<>();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (MatchTopic topic : list) {
            if (topic.code == null || topicChips.containsKey(topic.code)) {
                continue;
            }
            View chip = inflater.inflate(R.layout.item_partner_topic, group, false);
            ((TextView) chip.findViewById(R.id.tv_topic_name)).setText(topic.name == null ? topic.code : topic.name);
            chip.setOnClickListener(v -> toggleTopic(topic.code));
            group.addView(chip);
            topicChips.put(topic.code, chip);
            codes.add(topic.code);
        }
        selection.retainOnly(codes);
        paintTopics();
        TextView status = view.findViewById(R.id.tv_topics_status);
        if (topicChips.isEmpty()) {
            status.setText(R.string.find_partner_topics_empty);
            status.setVisibility(View.VISIBLE);
        } else {
            status.setVisibility(View.GONE);
        }
    }

    /** Đặt lựa chọn chủ đề theo bộ lọc đã lưu, ngay khi đã có CẢ danh sách chủ đề lẫn bộ lọc (hai lời gọi về không theo thứ tự cố định). */
    private void restoreSelection(@NonNull View view) {
        if (selectionRestored || topics == null || savedTopics == null) {
            return;
        }
        selectionRestored = true;
        selection.restore(savedTopics, topicChips.keySet());
        paintTopics();
    }

    // ------------------------------------------------------------------ chọn trên giao diện

    /** Bật hoặc tắt một chip trình độ. Chip cuối cùng đang bật không tắt được (server cần ít nhất một cờ): báo nhẹ và giữ nguyên. */
    private void toggleRange(View root, int index) {
        if (rangeOn[index] && !hasAnotherRangeOn(index)) {
            Toast.makeText(requireContext(), R.string.find_partner_range_min, Toast.LENGTH_SHORT).show();
            return;
        }
        rangeOn[index] = !rangeOn[index];
        paintRange(root);
    }

    private boolean hasAnotherRangeOn(int index) {
        for (int i = 0; i < rangeOn.length; i++) {
            if (i != index && rangeOn[i]) {
                return true;
            }
        }
        return false;
    }

    private void paintRange(View root) {
        for (int i = 0; i < rangeChips.length; i++) {
            root.findViewById(rangeChips[i]).setBackgroundResource(rangeOn[i] ? R.drawable.bg_partner_level_chip_selected : R.drawable.bg_partner_level_chip);
        }
        showLevel(root);
    }

    private MatchRange.Flags rangeFlags() {
        return new MatchRange.Flags(rangeOn[0], rangeOn[1], rangeOn[2]);
    }

    private void toggleTopic(String code) {
        if (selection.toggle(code) == TopicSelection.Toggle.LIMIT_REACHED) {
            Toast.makeText(requireContext(), R.string.find_partner_topics_max, Toast.LENGTH_SHORT).show();
            return;
        }
        paintTopics();
    }

    private void paintTopics() {
        for (Map.Entry<String, View> e : topicChips.entrySet()) {
            e.getValue().setBackgroundResource(selection.isSelected(e.getKey()) ? R.drawable.bg_partner_topic_chip_selected : R.drawable.bg_partner_topic_chip);
        }
    }

    /** "Trình độ của bạn: B1" và "Ghép cùng với người từ B1 đến B2" theo các chip đang bật (hai dải nếu các bậc chọn không liền nhau). */
    private void showLevel(@NonNull View view) {
        String shown = level == null ? "…" : level;
        ((TextView) view.findViewById(R.id.tv_level_title)).setText(getString(R.string.find_partner_level_title, shown));
        TextView subtitle = (TextView) view.findViewById(R.id.tv_level_subtitle);
        if (level == null) {
            subtitle.setText(getString(R.string.find_partner_level_subtitle, "…", "…"));
            return;
        }
        List<String[]> spans = MatchRange.levelSpans(level, rangeFlags());
        StringBuilder text = new StringBuilder(getString(R.string.find_partner_level_subtitle, spans.get(0)[0], spans.get(0)[1]));
        for (int i = 1; i < spans.size(); i++) {
            text.append(' ').append(getString(R.string.find_partner_level_subtitle_more, spans.get(i)[0], spans.get(i)[1]));
        }
        subtitle.setText(text);
    }

    // ------------------------------------------------------------------ bấm tìm

    /** Lưu bộ lọc lên server (lỗi thì báo và không tìm), xin quyền camera và micro, rồi vào hàng đợi và sang màn đang tìm. */
    private void onFind(@NonNull View view) {
        View button = view.findViewById(R.id.btn_find);
        button.setEnabled(false);
        MatchRange.Flags flags = rangeFlags();
        // Chưa tải được danh sách chủ đề thì KHÔNG gửi (null = giữ nguyên bộ lọc chủ đề đã lưu), tránh vô tình xóa chủ đề của người dùng
        List<String> chosen = topics == null ? null : selection.inOrder(topicChips.keySet());   // thứ tự chip trên màn hình
        matches.updatePreferences(flags.same, flags.lower, flags.higher, chosen, new AuthRepository.Callback<MatchPreferences>() {
            @Override
            public void onSuccess(MatchPreferences saved) {
                if (!isAdded()) {
                    return;
                }
                ((MainActivity) requireActivity()).withCallPermissions(FindPartnerFragment.this::startSearching);
                button.setEnabled(true);
            }

            @Override
            public void onError(String message) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), getString(R.string.match_save_prefs_failed, message), Toast.LENGTH_SHORT).show();
                    button.setEnabled(true);
                }
            }
        });
    }

    private void startSearching() {
        if (!isAdded()) {
            return;
        }
        MatchController.get().join();
        NavHostFragment.findNavController(this).navigate(R.id.action_findPartner_to_finding, summaryArgs());
    }

    /** Dòng tóm tắt lựa chọn cho màn đang tìm: trình độ, các chip trình độ chấp nhận, chủ đề. */
    @NonNull
    private Bundle summaryArgs() {
        List<String> names = new ArrayList<>();
        for (String code : selection.inOrder(topicChips.keySet())) {
            String name = MatchTopicNames.nameOf(requireContext(), code);
            if (name != null) {
                names.add(name);
            }
        }
        List<String> ranges = new ArrayList<>();
        if (rangeOn[0]) {
            ranges.add(getString(R.string.find_partner_range_same));
        }
        if (rangeOn[1]) {
            ranges.add(getString(R.string.find_partner_range_lower));
        }
        if (rangeOn[2]) {
            ranges.add(getString(R.string.find_partner_range_higher));
        }
        String range = String.join(", ", ranges);
        Bundle args = new Bundle();
        args.putString("level", level == null ? "" : level);
        args.putString("range", range);
        args.putString("topics", names.isEmpty() ? getString(R.string.finding_partner_no_topic) : String.join(", ", names));
        return args;
    }
}
