package com.example.pairup.profile.support;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;

/**
 * Màn Gửi góp ý / Báo lỗi - Figma 266:1559 (tab Góp ý) và 321:1620 (tab Báo lỗi).
 *
 * <p>Hai phần dùng chung header và cặp nút LOẠI: chọn "Góp ý" hiện đánh giá sao + nội dung,
 * chọn "Báo lỗi" hiện nhóm chip "Lỗi xảy ra ở đâu?" + mô tả lỗi + hàng đính kèm ảnh.</p>
 *
 * <p>Nút "Gửi góp ý" là thiết kế thêm (frame Figma mới chỉ có "Gửi báo lỗi"), dùng cùng
 * style gradient để hai tab đồng nhất. Gửi xong hiện dialog xác nhận rồi quay lại màn
 * Trợ giúp; chưa có backend nên chưa đẩy dữ liệu đi đâu.</p>
 */
public class FeedbackFragment extends Fragment {

    private static final int STAR_COUNT = 5;

    private View btnTypeFeedback;
    private View btnTypeBug;
    private View groupFeedback;
    private View groupBug;

    private EditText etFeedbackContent;
    private EditText etBugContent;

    private ImageView[] stars;

    /** Số sao đang chọn (1..5); TODO: gửi kèm khi có API. */
    private int rating = STAR_COUNT;

    public FeedbackFragment() {
        super(R.layout.fragment_feedback);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        btnTypeFeedback = view.findViewById(R.id.btn_type_feedback);
        btnTypeBug = view.findViewById(R.id.btn_type_bug);
        groupFeedback = view.findViewById(R.id.group_feedback);
        groupBug = view.findViewById(R.id.group_bug);
        etFeedbackContent = view.findViewById(R.id.et_feedback_content);
        etBugContent = view.findViewById(R.id.et_bug_content);

        view.findViewById(R.id.btn_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        btnTypeFeedback.setOnClickListener(v -> showMode(false));
        btnTypeBug.setOnClickListener(v -> showMode(true));
        showMode(false);

        stars = new ImageView[]{
                view.findViewById(R.id.star_1),
                view.findViewById(R.id.star_2),
                view.findViewById(R.id.star_3),
                view.findViewById(R.id.star_4),
                view.findViewById(R.id.star_5),
        };
        for (int i = 0; i < stars.length; i++) {
            final int value = i + 1;
            stars[i].setOnClickListener(v -> setRating(value));
        }
        setRating(rating);

        int[] chipIds = {
                R.id.chip_login, R.id.chip_match, R.id.chip_call,
                R.id.chip_ai, R.id.chip_notification,
        };
        for (int chipId : chipIds) {
            View chip = view.findViewById(chipId);
            // Chip chọn nhiều: mỗi lần chạm bật/tắt, màu lấy từ state_selected của drawable.
            chip.setOnClickListener(v -> chip.setSelected(!chip.isSelected()));
        }

        view.findViewById(R.id.btn_send_feedback).setOnClickListener(v -> send(false));
        view.findViewById(R.id.btn_send_bug).setOnClickListener(v -> send(true));

        // Dialog xác nhận đã đóng -> quay về màn Trợ giúp.
        getParentFragmentManager().setFragmentResultListener(
                FeedbackSuccessDialogFragment.RESULT_KEY, this, (key, result) -> {
                    if (isAdded()) {
                        NavHostFragment.findNavController(this).navigateUp();
                    }
                });
    }

    /** Đổi giữa 2 tab Góp ý / Báo lỗi. */
    private void showMode(boolean bugReport) {
        btnTypeFeedback.setSelected(!bugReport);
        btnTypeBug.setSelected(bugReport);
        groupFeedback.setVisibility(bugReport ? View.GONE : View.VISIBLE);
        groupBug.setVisibility(bugReport ? View.VISIBLE : View.GONE);
    }

    private void setRating(int value) {
        rating = value;
        int active = ContextCompat.getColor(requireContext(), R.color.feedback_star_active);
        int inactive = ContextCompat.getColor(requireContext(), R.color.feedback_star_inactive);

        for (int i = 0; i < stars.length; i++) {
            stars[i].setImageTintList(ColorStateList.valueOf(i < value ? active : inactive));
            // Chuỗi dạng số nhiều: TalkBack đọc "3 sao" thay vì chuỗi format thô.
            stars[i].setContentDescription(getResources()
                    .getQuantityString(R.plurals.feedback_star, i + 1, i + 1));
        }
    }

    private void send(boolean bugReport) {
        EditText input = bugReport ? etBugContent : etFeedbackContent;
        String content = input.getText().toString().trim();
        if (content.isEmpty()) {
            input.setError(getString(R.string.feedback_content_required));
            input.requestFocus();
            return;
        }

        // TODO: gọi API gửi góp ý / báo lỗi (kèm rating và các chip đã chọn) khi có backend.
        showSuccessDialog(bugReport);
    }

    private void showSuccessDialog(boolean bugReport) {
        FeedbackSuccessDialogFragment dialog = FeedbackSuccessDialogFragment.newInstance(
                bugReport ? R.string.feedback_sent_title_bug : R.string.feedback_sent_title,
                bugReport ? R.string.feedback_sent_message_bug : R.string.feedback_sent_message);

        if (getParentFragmentManager().isStateSaved()
                || getParentFragmentManager().findFragmentByTag(FeedbackSuccessDialogFragment.TAG) != null) {
            return;
        }
        dialog.show(getParentFragmentManager(), FeedbackSuccessDialogFragment.TAG);
    }
}
