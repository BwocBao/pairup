package com.example.pairup.profile.support;

import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.network.ApiModels.FeedbackRequest;

/**
 * Màn Gửi góp ý / Báo lỗi - Figma 266:1559 (tab Góp ý) và 321:1620 (tab Báo lỗi).
 *
 * <p>Hai phần dùng chung header và cặp nút LOẠI: chọn "Góp ý" hiện đánh giá sao + nội dung,
 * chọn "Báo lỗi" hiện nhóm chip "Lỗi xảy ra ở đâu?" + mô tả lỗi + hàng đính kèm ảnh.</p>
 *
 * <p>Nút "Gửi góp ý" là thiết kế thêm (frame Figma mới chỉ có "Gửi báo lỗi"), dùng cùng
 * style gradient để hai tab đồng nhất.</p>
 *
 * <p>Gửi thật qua {@link FeedbackViewModel}: {@code POST /api/feedback}, rồi nếu tab Báo lỗi có chọn ảnh thì
 * {@code POST /api/feedback/{id}/screenshot}. Góp ý không mất khi ảnh lỗi (báo riêng một dòng). Gửi xong hiện hộp thoại cảm ơn rồi quay lại
 * màn Trợ giúp; gửi lỗi (mạng, quá 5 lần mỗi giờ) thì giữ nguyên biểu mẫu.</p>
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
    private View[] chips;
    private TextView tvAttach;
    private View tvAttachRemove;
    private View btnSendFeedback;
    private View btnSendBug;

    private FeedbackViewModel viewModel;

    /** Số sao đang chọn (1..5), gửi kèm khi là góp ý. */
    private int rating = STAR_COUNT;

    /** Ảnh chụp màn hình đã chọn ở tab Báo lỗi (null nếu chưa chọn). Bộ chọn ảnh của hệ thống nên không cần xin quyền đọc ảnh. */
    @Nullable
    private Uri screenshot;

    private final ActivityResultLauncher<PickVisualMediaRequest> picker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {                       // đóng bộ chọn mà không chọn gì thì giữ nguyên
                    screenshot = uri;
                    showAttachment();
                }
            });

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

        // Thứ tự PHẢI khớp FeedbackForm.AREA_CODES: Đăng nhập, Ghép cặp, Âm thanh/Cuộc gọi, Gia sư AI, Thông báo.
        int[] chipIds = {
                R.id.chip_login, R.id.chip_match, R.id.chip_call,
                R.id.chip_ai, R.id.chip_notification,
        };
        chips = new View[chipIds.length];
        for (int i = 0; i < chipIds.length; i++) {
            View chip = view.findViewById(chipIds[i]);
            chips[i] = chip;
            // Chip chọn nhiều: mỗi lần chạm bật/tắt, màu lấy từ state_selected của drawable.
            chip.setOnClickListener(v -> chip.setSelected(!chip.isSelected()));
        }

        tvAttach = view.findViewById(R.id.tv_attach);
        tvAttachRemove = view.findViewById(R.id.tv_attach_remove);
        view.findViewById(R.id.row_attach).setOnClickListener(v -> picker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));
        tvAttachRemove.setOnClickListener(v -> {
            screenshot = null;
            showAttachment();
        });
        showAttachment();

        btnSendFeedback = view.findViewById(R.id.btn_send_feedback);
        btnSendBug = view.findViewById(R.id.btn_send_bug);
        btnSendFeedback.setOnClickListener(v -> send(false));
        btnSendBug.setOnClickListener(v -> send(true));

        viewModel = new ViewModelProvider(this).get(FeedbackViewModel.class);
        viewModel.getSending().observe(getViewLifecycleOwner(), sending -> {
            boolean busy = Boolean.TRUE.equals(sending);
            btnSendFeedback.setEnabled(!busy);
            btnSendBug.setEnabled(!busy);
            btnSendFeedback.setAlpha(busy ? 0.5f : 1f);
            btnSendBug.setAlpha(busy ? 0.5f : 1f);
        });
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
        viewModel.getDone().observe(getViewLifecycleOwner(), event -> {
            FeedbackViewModel.Result result = event == null ? null : event.getContentIfNotHandled();
            if (result == null) {
                return;
            }
            if (result.outcome == FeedbackViewModel.Outcome.SENT_WITHOUT_IMAGE) {
                // Góp ý đã tới server; chỉ ảnh bị mất: nói rõ thay vì làm người dùng tưởng cả góp ý hỏng
                Toast.makeText(requireContext(), getString(R.string.feedback_image_failed, result.imageProblem), Toast.LENGTH_LONG).show();
            }
            showSuccessDialog(btnTypeBug.isSelected());
        });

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
        boolean[] selected = new boolean[chips.length];
        for (int i = 0; i < chips.length; i++) {
            selected[i] = chips[i].isSelected();
        }
        FeedbackRequest request = FeedbackForm.toRequest(bugReport, input.getText().toString(), rating, selected);
        if (request == null) {
            input.setError(getString(R.string.feedback_content_required));
            input.requestFocus();
            return;
        }
        // Ảnh chỉ có ở tab Báo lỗi (hàng đính kèm nằm trong nhóm đó)
        viewModel.submit(requireContext().getContentResolver(), request, bugReport ? screenshot : null);
    }

    /** Hàng đính kèm: chưa chọn thì hiện lời mời chọn; đã chọn thì báo "đã chọn 1 ảnh" kèm nút Bỏ ảnh. */
    private void showAttachment() {
        boolean has = screenshot != null;
        tvAttach.setText(has ? R.string.feedback_attach_selected : R.string.feedback_attach);
        tvAttachRemove.setVisibility(has ? View.VISIBLE : View.GONE);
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
