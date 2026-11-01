package com.example.pairup.home;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.ArrayList;
import java.util.List;

/**
 * Sheet "Đổi" mục tiêu mỗi ngày - Figma 299:2260.
 *
 * <p>Bốn lựa chọn 5/10/15/30 phút; chọn một dòng rồi bấm "Lưu" để trả mục tiêu mới
 * về {@link TodayGoalFragment}, nơi gọi server lưu lại. Dòng được chọn sẵn là mục tiêu ĐANG ĐẶT trong hồ sơ (không phải mục tiêu của hôm nay).
 * Mục tiêu mới chỉ áp dụng từ ngày mai nên số liệu hôm nay không đổi.</p>
 */
public class ChangeGoalBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "change_goal_sheet";
    public static final String REQUEST_KEY = "change_goal_request";
    public static final String RESULT_TARGET = "target";
    public static final String ARG_TARGET = "arg_target";

    private int currentTarget = 10;
    private GoalOptionAdapter adapter;

    public ChangeGoalBottomSheetFragment() {
        super(R.layout.fragment_change_goal_bottom_sheet);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        if (args != null) {
            currentTarget = args.getInt(ARG_TARGET, currentTarget);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        List<GoalOptionAdapter.Option> options = new ArrayList<>();
        options.add(new GoalOptionAdapter.Option(5,
                getString(R.string.goal_option_5),
                getString(R.string.goal_option_5_note),
                ""));
        options.add(new GoalOptionAdapter.Option(10,
                getString(R.string.goal_option_10),
                getString(R.string.goal_option_10_note),
                getString(R.string.goal_option_10_recommended)));
        options.add(new GoalOptionAdapter.Option(15,
                getString(R.string.goal_option_15),
                getString(R.string.goal_option_15_note),
                ""));
        options.add(new GoalOptionAdapter.Option(30,
                getString(R.string.goal_option_30),
                getString(R.string.goal_option_30_note),
                ""));

        RecyclerView list = view.findViewById(R.id.rv_goal_options);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new GoalOptionAdapter(options, currentTarget,
                minutes -> adapter.setSelectedMinutes(minutes));
        list.setAdapter(adapter);

        view.findViewById(R.id.btn_goal_save).setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putInt(RESULT_TARGET, adapter.getSelectedMinutes());
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
            dismiss();
        });
    }

    @Override
    public void onStart() {
        super.onStart();

        Dialog dialog = getDialog();
        if (dialog == null) {
            return;
        }
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        // App chạy edge-to-edge nên cửa sổ sheet phủ xuống cả vùng thanh điều hướng hệ thống.
        // Cộng thêm inset dưới vào padding để nền sheet (không phải nền trắng mặc định)
        // lấp kín dải dưới cùng.
        View content = getView();
        if (content != null) {
            int basePaddingBottom = content.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
                        basePaddingBottom + bars.bottom);
                return insets;
            });
            ViewCompat.requestApplyInsets(content);
        }

        if (dialog instanceof BottomSheetDialog) {
            BottomSheetDialog sheetDialog = (BottomSheetDialog) dialog;
            FrameLayout sheet = sheetDialog.findViewById(
                    com.google.android.material.R.id.design_bottom_sheet);
            if (sheet == null) {
                return;
            }
            sheet.setBackgroundResource(android.R.color.transparent);

            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }
}
