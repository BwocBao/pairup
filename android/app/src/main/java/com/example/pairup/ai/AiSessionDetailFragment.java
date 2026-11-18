package com.example.pairup.ai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiSessionDetail;
import com.example.pairup.network.ApiModels.AiTurn;

import java.util.List;

/**
 * Xem lại một buổi với gia sư AI (mở từ Lịch sử, tab "Với AI"): từng lượt (câu mình nói, thẻ sửa lỗi, lời gia sư) và ba nút: "Xem nhận xét", "Tiếp tục buổi này",
 * "Xóa buổi" (có hỏi lại). Buổi đang chạy chỉ xem được hội thoại (chưa có nhận xét, chưa tiếp tục hay xóa được).
 */
public class AiSessionDetailFragment extends Fragment {

    public static final String ARG_SESSION_ID = "sessionId";

    private AiSessionDetailViewModel viewModel;
    private TextView tvTitle;
    private TextView tvInfo;
    private LinearLayout llTurns;
    private TextView tvEmpty;
    private View progress;
    private View btnFeedback;
    private View btnResume;
    private View btnDelete;

    public AiSessionDetailFragment() {
        super(R.layout.fragment_ai_session_detail);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvTitle = view.findViewById(R.id.tv_detail_title);
        tvInfo = view.findViewById(R.id.tv_detail_info);
        llTurns = view.findViewById(R.id.ll_turns);
        tvEmpty = view.findViewById(R.id.tv_detail_empty);
        progress = view.findViewById(R.id.detail_progress);
        btnFeedback = view.findViewById(R.id.btn_detail_feedback);
        btnResume = view.findViewById(R.id.btn_detail_resume);
        btnDelete = view.findViewById(R.id.btn_detail_delete);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        btnFeedback.setOnClickListener(v -> openFeedback());
        btnResume.setOnClickListener(v -> resume());
        btnDelete.setOnClickListener(v -> confirmDelete());

        Bundle args = getArguments();
        String id = args == null ? null : args.getString(ARG_SESSION_ID);
        viewModel = new ViewModelProvider(this).get(AiSessionDetailViewModel.class);
        if (id == null) {
            NavHostFragment.findNavController(this).navigateUp();
            return;
        }
        viewModel.init(id);
        viewModel.getDetail().observe(getViewLifecycleOwner(), detail -> render());
        viewModel.getLoading().observe(getViewLifecycleOwner(), loading -> render());
        viewModel.getMessage().observe(getViewLifecycleOwner(), event -> {
            String text = event == null ? null : event.getContentIfNotHandled();
            if (text != null && isAdded()) {
                Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show();
            }
        });
        viewModel.getDeleted().observe(getViewLifecycleOwner(), event -> {
            Boolean done = event == null ? null : event.getContentIfNotHandled();
            if (done != null && isAdded()) {
                Toast.makeText(requireContext(), R.string.ai_detail_deleted, Toast.LENGTH_SHORT).show();
                NavHostFragment.findNavController(this).navigateUp();
            }
        });
        render();
    }

    private void render() {
        AiSessionDetail detail = viewModel.getDetail().getValue();
        boolean loading = Boolean.TRUE.equals(viewModel.getLoading().getValue());
        progress.setVisibility(loading && detail == null ? View.VISIBLE : View.GONE);
        if (detail == null || detail.session == null) {
            return;
        }
        AiSession session = detail.session;
        boolean active = "ACTIVE".equals(session.status);
        tvTitle.setText(session.scenarioTitle == null ? getString(R.string.practice_default_title) : session.scenarioTitle);
        tvInfo.setText(active
                ? getString(R.string.ai_detail_info_active, session.turnCount)
                : getString(R.string.ai_detail_info, session.turnCount, session.speakingSeconds / 60));

        llTurns.removeAllViews();
        int shown = 0;
        List<AiTurn> turns = detail.turns;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        if (turns != null) {
            for (AiTurn turn : turns) {
                AiTurnView v = AiTurnView.from(turn);
                if (v.isEmpty()) {
                    continue;
                }
                shown++;
                View row = inflater.inflate(R.layout.item_ai_turn, llTurns, false);
                bindTurn(row, v);
                llTurns.addView(row);
            }
        }
        tvEmpty.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);

        btnFeedback.setVisibility(!active && session.turnCount > 0 ? View.VISIBLE : View.GONE);
        btnResume.setVisibility(session.turnCount > 0 ? View.VISIBLE : View.GONE);
        btnDelete.setVisibility(active ? View.GONE : View.VISIBLE);
    }

    private void bindTurn(@NonNull View row, @NonNull AiTurnView turn) {
        View user = row.findViewById(R.id.ll_turn_user);
        user.setVisibility(turn.learnerText.isEmpty() ? View.GONE : View.VISIBLE);
        ((TextView) row.findViewById(R.id.tv_turn_user)).setText(turn.learnerText);

        View correction = row.findViewById(R.id.ll_turn_correction);
        TutorCorrection c = turn.correction;
        correction.setVisibility(c == null ? View.GONE : View.VISIBLE);
        if (c != null) {
            ((TextView) row.findViewById(R.id.tv_turn_corrected)).setText(getString(R.string.practice_correction_should_say, c.getCorrected()));
            TextView note = row.findViewById(R.id.tv_turn_note);
            note.setText(c.getExplanation());
            note.setVisibility(c.getExplanation().isEmpty() ? View.GONE : View.VISIBLE);
        }

        TextView ai = row.findViewById(R.id.tv_turn_ai);
        ai.setVisibility(turn.aiReply.isEmpty() ? View.GONE : View.VISIBLE);
        ai.setText(turn.aiReply);
    }

    @Nullable
    private AiSession session() {
        AiSessionDetail detail = viewModel.getDetail().getValue();
        return detail == null ? null : detail.session;
    }

    private void openFeedback() {
        AiSession session = session();
        if (session == null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(PracticeResultFragment.ARG_SESSION_ID, session.id);
        args.putString(PracticeResultFragment.ARG_TOPIC_ID, session.scenarioId);
        args.putString(PracticeResultFragment.ARG_TOPIC_NAME, session.scenarioTitle);
        NavHostFragment.findNavController(this).navigate(R.id.action_aiDetail_to_result, args);
    }

    /** Tiếp tục buổi này: màn luyện tạo buổi mới nối tiếp (server báo 409 nếu buổi này đã được tiếp tục rồi). */
    private void resume() {
        AiSession session = session();
        if (session == null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(PracticeFragment.ARG_TOPIC_ID, session.scenarioId);
        args.putString(PracticeFragment.ARG_TOPIC_NAME, session.scenarioTitle);
        args.putString(PracticeFragment.ARG_RESUME_SESSION_ID, session.id);
        NavHostFragment.findNavController(this).navigate(R.id.action_aiDetail_to_practice, args);
    }

    private void confirmDelete() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ai_detail_delete_title)
                .setMessage(R.string.ai_detail_delete_message)
                .setPositiveButton(R.string.ai_detail_delete_confirm, (d, w) -> viewModel.delete())
                .setNegativeButton(R.string.ai_memory_delete_cancel, null)
                .show();
    }
}
