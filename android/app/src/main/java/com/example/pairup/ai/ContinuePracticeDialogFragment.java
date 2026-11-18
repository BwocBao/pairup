package com.example.pairup.ai;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.example.pairup.R;

/**
 * Dialog "Tiếp tục buổi trước?" - Figma 417:2973 (Frame 322).
 *
 * <p>Hai lựa chọn: "Tiếp tục" tạo buổi nối tiếp buổi trước (gia sư nhớ ngữ cảnh và mở lại bằng một câu nhắc lại),
 * "Bắt đầu buổi mới" giữ chủ đề đó nhưng luyện lại từ đầu.</p>
 */
public class ContinuePracticeDialogFragment extends DialogFragment {

    public static final String TAG = "continue_practice_dialog";
    public static final String REQUEST_KEY = "continue_practice";
    /** true: mở lại đúng chỗ đã dừng; false: luyện lại chủ đề từ đầu. */
    public static final String RESULT_RESUME = "resume";
    public static final String RESULT_TOPIC_ID = "topicId";

    public static final String ARG_TOPIC_NAME = "topicName";
    /** Số lượt nói của buổi trước. */
    public static final String ARG_TURNS = "turns";

    /** Khung Figma 331px quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 284;

    public ContinuePracticeDialogFragment() {
        super(R.layout.dialog_continue_practice);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        if (args != null) {
            String topicName = args.getString(ARG_TOPIC_NAME);
            if (topicName != null) {
                ((TextView) view.findViewById(R.id.tv_continue_topic)).setText(topicName);
            }
            int turns = args.getInt(ARG_TURNS, 0);
            ((TextView) view.findViewById(R.id.tv_continue_percent))
                    .setText(getResources().getQuantityString(R.plurals.continue_practice_turns, turns, turns));
        }

        view.findViewById(R.id.btn_continue).setOnClickListener(v -> sendResult(true));
        view.findViewById(R.id.btn_restart).setOnClickListener(v -> sendResult(false));
    }

    private void sendResult(boolean resume) {
        Bundle result = new Bundle();
        result.putBoolean(RESULT_RESUME, resume);
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        dismiss();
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
        int width = Math.round(DIALOG_WIDTH_DP * getResources().getDisplayMetrics().density);
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
