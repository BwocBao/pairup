package com.example.pairup.profile;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.core.ui.AvatarImages;
import com.example.pairup.network.ApiModels.AverageSkills;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.network.ApiModels.User;
import com.example.pairup.progress.ProgressStats;
import com.example.pairup.progress.ProgressViewModel;
import com.example.pairup.progress.SkillRows;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.List;

/**
 * Tab Hồ sơ - Figma 236:870.
 * Bấm icon bút chì -> Chỉnh sửa hồ sơ; bấm icon cài đặt -> Cài đặt; bấm ảnh -> đổi hoặc xóa ảnh đại diện;
 * "Xem tiến bộ" -> Tiến bộ; hàng "Lịch sử luyện tập" -> Lịch sử; thẻ chuỗi ngày -> Chuỗi ngày luyện.
 *
 * <p>Mọi số đều là dữ liệu thật từ server: tên, email, trình độ, ảnh đại diện, chuỗi ngày ({@link ProfileViewModel}) và khối "TUẦN NÀY" cùng hàng icon 7 ngày
 * ({@link ProgressViewModel}). "Kỹ năng trung bình" lấy từ {@code averageSkills} (trung bình các buổi AI có điểm gần đây, xem {@link ProfileSkills}); chưa có buổi nào có điểm
 * thì chỉ ghi "chưa có", không bịa số.</p>
 */
public class ProfileFragment extends Fragment {

    private ProfileViewModel viewModel;
    private ProgressViewModel progressViewModel;
    private AvatarActions avatarActions;

    public ProfileFragment() {
        super(R.layout.fragment_profile);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        progressViewModel = new ViewModelProvider(requireActivity()).get(ProgressViewModel.class);
        avatarActions = new AvatarActions(this, viewModel);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);

        view.findViewById(R.id.btn_edit_profile).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_edit));

        view.findViewById(R.id.btn_settings).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_settings));

        view.findViewById(R.id.btn_see_progress).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_progress));

        view.findViewById(R.id.row_history).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_history));

        // Chi tiết chuỗi ngày: màn "Chuỗi ngày luyện" (Figma 287:919) - lịch tháng, kỷ lục, lời nhắc
        view.findViewById(R.id.card_streak).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_streak));

        ShapeableImageView avatar = view.findViewById(R.id.iv_profile_avatar);
        avatar.setOnClickListener(v -> avatarActions.showMenu());
        view.findViewById(R.id.badge_profile_avatar).setOnClickListener(v -> avatarActions.showMenu());

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> render(view, user));
        viewModel.getStreakDays().observe(getViewLifecycleOwner(), days -> {
            if (days != null) {
                ((TextView) view.findViewById(R.id.tv_streak_days)).setText(getString(R.string.profile_streak_days_format, days));
            }
        });
        viewModel.getAvatarBusy().observe(getViewLifecycleOwner(), busy ->
                avatar.setAlpha(Boolean.TRUE.equals(busy) ? 0.5f : 1f));
        viewModel.getNotice().observe(getViewLifecycleOwner(), event -> {
            ProfileViewModel.Notice notice = event.getContentIfNotHandled();
            if (notice == ProfileViewModel.Notice.AVATAR_UPDATED) {
                Toast.makeText(requireContext(), R.string.avatar_updated, Toast.LENGTH_SHORT).show();
            } else if (notice == ProfileViewModel.Notice.AVATAR_REMOVED) {
                Toast.makeText(requireContext(), R.string.avatar_removed, Toast.LENGTH_SHORT).show();
            }
        });
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });

        progressViewModel.getProgress().observe(getViewLifecycleOwner(), data -> {
            renderWeek(view, data);
            renderSkills(view, data == null ? null : data.averageSkills);
        });

        viewModel.refresh();
    }

    @Override
    public void onResume() {
        super.onResume();
        progressViewModel.refresh();        // số tuần này đổi sau mỗi buổi luyện
    }

    /** "KỸ NĂNG TRUNG BÌNH": thẻ có các dòng (điểm và thanh), hoặc dòng "chưa có" khi chưa có buổi AI nào có điểm. */
    private void renderSkills(View root, @Nullable AverageSkills skills) {
        LinearLayout card = root.findViewById(R.id.card_skills);
        TextView empty = root.findViewById(R.id.tv_skills_empty);
        card.removeAllViews();
        List<ProfileSkills.Row> rows = ProfileSkills.build(skills);
        card.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < rows.size(); i++) {
            ProfileSkills.Row row = rows.get(i);
            View item = inflater.inflate(R.layout.item_profile_skill, card, false);
            ((TextView) item.findViewById(R.id.tv_profile_skill_name)).setText(skillName(row.kind));
            ((TextView) item.findViewById(R.id.tv_profile_skill_score)).setText(
                    row.score == null ? getString(R.string.progress_empty_value) : getString(R.string.profile_skill_percent, row.score));
            ((ProgressBar) item.findViewById(R.id.pb_profile_skill)).setProgress(row.progress());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = i == 0 ? 0 : Math.round(28 * getResources().getDisplayMetrics().density);
            card.addView(item, lp);
        }
    }

    private int skillName(SkillRows.Kind kind) {
        switch (kind) {
            case GRAMMAR:
                return R.string.profile_skill_grammar;
            case VOCABULARY:
                return R.string.profile_skill_vocabulary;
            case FLUENCY:
                return R.string.progress_skill_fluency;
            case PRONUNCIATION:
            default:
                return R.string.profile_skill_pronunciation;
        }
    }

    /**
     * Vẽ khối "TUẦN NÀY" và hàng icon 7 ngày từ {@code GET /api/progress}. Chưa tải xong (hoặc lỗi lần đầu) thì để dấu gạch và icon rỗng,
     * không hiện số của lần trước hay số mẫu. Số theo TUẦN LỊCH (thứ hai đến hôm nay) cho khớp hàng icon bên trên.
     */
    private void renderWeek(View root, @Nullable ProgressResponse data) {
        TextView minutes = root.findViewById(R.id.tv_stat_minutes);
        TextView reached = root.findViewById(R.id.tv_stat_reached);
        TextView streak = root.findViewById(R.id.tv_stat_streak);
        ViewGroup icons = root.findViewById(R.id.row_week_icons);
        if (data == null || data.chart == null) {
            minutes.setText(R.string.progress_empty_value);
            reached.setText(R.string.progress_empty_value);
            streak.setText(R.string.progress_empty_value);
            for (int i = 0; i < icons.getChildCount(); i++) {
                ((ImageView) icons.getChildAt(i)).setImageResource(R.drawable.ic_profile_circle_empty);
            }
            return;
        }
        minutes.setText(getString(R.string.progress_minutes_format, ProgressStats.minutesOf(ProgressStats.weekToDateSeconds(data.chart))));
        reached.setText(getString(R.string.profile_stat_reached_format, ProgressStats.weekToDateReached(data.chart), ProgressStats.WEEK_DAYS));
        streak.setText(String.valueOf(data.streak == null ? 0 : data.streak.current));

        ProgressStats.DayMark[] marks = ProgressStats.weekMarks(data.chart);
        for (int i = 0; i < icons.getChildCount() && i < marks.length; i++) {
            int icon;
            switch (marks[i]) {
                case REACHED:
                    icon = R.drawable.ic_profile_check_circle;
                    break;
                case FLAME:
                    icon = R.drawable.ic_profile_flame_small;
                    break;
                default:
                    icon = R.drawable.ic_profile_circle_empty;
                    break;
            }
            ((ImageView) icons.getChildAt(i)).setImageResource(icon);
        }
    }

    /** Vẽ phần thông tin cá nhân từ hồ sơ thật; chưa tải xong thì để tạm tên và email trống (không hiện dữ liệu của người khác). */
    private void render(View root, @Nullable User user) {
        TextView name = root.findViewById(R.id.tv_profile_name);
        TextView email = root.findViewById(R.id.tv_profile_email);
        TextView level = root.findViewById(R.id.tv_profile_level);
        ShapeableImageView avatar = root.findViewById(R.id.iv_profile_avatar);
        if (user == null) {
            name.setText("");
            email.setText("");
            level.setText("");
            AvatarImages.bind(avatar, null, null);
            return;
        }
        name.setText(user.displayName);
        email.setText(user.email);
        level.setText(getString(R.string.profile_level_format, user.level));
        AvatarImages.bind(avatar, user.avatarUrl, user.displayName);
    }
}
