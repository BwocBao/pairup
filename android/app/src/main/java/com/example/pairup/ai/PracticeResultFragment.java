package com.example.pairup.ai;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AiFeedback;

/**
 * Màn "Nhận xét buổi luyện" - Figma 421:3480.
 *
 * <p>Tải nhận xét của server theo mã buổi ({@code GET /api/ai/sessions/{id}/feedback}): server chấm ở nền nên lúc đầu có thể là PENDING, màn hỏi lại
 * mỗi 1,5 giây (tối đa khoảng một phút). OK thì hiện điểm, số từ/phút, lỗi cần sửa, từ vựng mới, gợi ý; INSUFFICIENT (nói quá ít) và FAILED (chấm lỗi)
 * hiện một dòng giải thích. "Luyện lại" mở lại đúng chủ đề; "Về trang chủ" quay về tab Trang chủ.</p>
 */
public class PracticeResultFragment extends Fragment {

    public static final String ARG_SESSION_ID = "sessionId";
    public static final String ARG_TOPIC_ID = "topicId";
    public static final String ARG_TOPIC_NAME = "topicName";

    private static final long POLL_MS = 1_500L;
    private static final int MAX_POLLS = 40;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AiRepository repository = new AiRepository();
    private String sessionId;
    private int polls;
    private boolean leveledUpShown;
    private View content;
    private View loading;
    private TextView loadingText;
    private View progress;
    private View retry;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_practice_result, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        sessionId = args == null ? null : args.getString(ARG_SESSION_ID);
        String topicId = args == null ? null : args.getString(ARG_TOPIC_ID);
        String name = args == null ? null : args.getString(ARG_TOPIC_NAME);

        ((TextView) view.findViewById(R.id.tv_topic_name)).setText(name == null ? "" : name);
        content = view.findViewById(R.id.result_content);
        loading = view.findViewById(R.id.ll_result_loading);
        loadingText = view.findViewById(R.id.tv_result_loading);
        progress = view.findViewById(R.id.pb_result_loading);
        retry = view.findViewById(R.id.btn_result_retry);
        retry.setOnClickListener(v -> {
            polls = 0;
            load();
        });

        NavController navController = NavHostFragment.findNavController(this);
        AppCompatButton again = view.findViewById(R.id.btn_again);
        again.setOnClickListener(v -> {
            Bundle bundle = new Bundle();
            bundle.putString(PracticeFragment.ARG_TOPIC_ID, topicId);
            navController.navigate(R.id.action_result_to_practice, bundle);
        });
        view.findViewById(R.id.btn_home).setOnClickListener(v ->
                navController.navigate(R.id.action_result_to_home));

        view.findViewById(R.id.btn_result_home).setOnClickListener(v ->
                navController.navigate(R.id.action_result_to_home));

        showLoading(getString(R.string.practice_result_loading), true);
        load();
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    private void load() {
        if (sessionId == null) {
            showLoading(getString(R.string.practice_result_failed), false);
            return;
        }
        showLoading(getString(R.string.practice_result_loading), true);
        repository.feedback(sessionId, new AuthRepository.Callback<AiFeedback>() {
            @Override
            public void onSuccess(AiFeedback data) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                PracticeResult result = PracticeResult.from(data);
                if (result.isPending()) {
                    polls++;
                    if (polls >= MAX_POLLS) {
                        showLoading(getString(R.string.practice_result_slow), false);
                    } else {
                        handler.postDelayed(PracticeResultFragment.this::load, POLL_MS);
                    }
                    return;
                }
                show(result);
            }

            @Override
            public void onError(String message) {
                if (isAdded() && getView() != null) {
                    showLoading(message, false);
                }
            }
        });
    }

    private void showLoading(@NonNull String message, boolean busy) {
        content.setVisibility(View.GONE);
        loading.setVisibility(View.VISIBLE);
        loadingText.setText(message);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        retry.setVisibility(busy ? View.GONE : View.VISIBLE);
    }

    private void show(@NonNull PracticeResult result) {
        View view = requireView();
        if (!result.isOk()) {
            showLoading(getString(PracticeResult.INSUFFICIENT.equals(result.getStatus())
                    ? R.string.practice_result_insufficient : R.string.practice_result_failed), false);
            retry.setVisibility(View.GONE);
            return;
        }
        loading.setVisibility(View.GONE);
        content.setVisibility(View.VISIBLE);

        TextView score = view.findViewById(R.id.tv_score);
        TextView scoreLabel = view.findViewById(R.id.tv_score_label);
        TextView stats = view.findViewById(R.id.tv_stats);
        TextView tip = view.findViewById(R.id.tv_tip);
        LinearLayout errors = view.findViewById(R.id.ll_errors);
        ViewGroup vocab = view.findViewById(R.id.ll_vocab);

        score.setText(String.valueOf(result.getScore()));
        String label = getString(scoreLabel(result.getScore()));
        Integer delta = result.getDeltaVsPrevious();
        scoreLabel.setText(delta == null || delta == 0 ? label
                : label + " · " + getString(R.string.practice_result_delta, delta));
        stats.setText(getString(R.string.practice_result_stats,
                result.getWordsPerMinute(), result.getMistakes(), result.getNewWords()));
        String tipText = result.getTip().isEmpty() ? getString(R.string.practice_result_tip_default) : result.getTip();
        tip.setText(highlightQuotes(getString(R.string.practice_result_tip, tipText)));
        PracticeScoreRingView ring = view.findViewById(R.id.ring_score);
        ring.setScore(result.getScore());

        bindErrors(errors, result);
        bindVocabulary(vocab, result);

        String levelUp = result.getLevelUpTo();
        if (levelUp != null && !leveledUpShown) {
            leveledUpShown = true;
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.practice_result_level_up_title)
                    .setMessage(getString(R.string.practice_result_level_up_message, levelUp))
                    .setPositiveButton(R.string.practice_result_level_up_ok, null)
                    .show();
        }
    }

    private int scoreLabel(int score) {
        if (score >= 85) {
            return R.string.practice_result_score_great;
        }
        if (score >= 70) {
            return R.string.practice_result_score_good;
        }
        return R.string.practice_result_score_need_work;
    }

    private void bindErrors(@NonNull LinearLayout container, @NonNull PracticeResult result) {
        container.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        if (result.getCorrections().isEmpty()) {
            TextView empty = (TextView) inflater.inflate(R.layout.item_practice_error_row, container, false);
            empty.setText(R.string.practice_result_no_errors);
            container.addView(empty);
            return;
        }

        int arrowColor = ContextCompat.getColor(requireContext(), R.color.white);
        int wrongColor = ContextCompat.getColor(requireContext(), R.color.practice_wrong);
        int correctedColor = ContextCompat.getColor(requireContext(), R.color.practice_correction_stroke);
        for (TutorCorrection correction : result.getCorrections()) {
            TextView row = (TextView) inflater.inflate(R.layout.item_practice_error_row, container, false);
            String arrow = "  →  ";
            SpannableString text = new SpannableString(
                    correction.getOriginal() + arrow + correction.getCorrected());
            int originalEnd = correction.getOriginal().length();
            // Câu đã nói: gạch ngang, màu đỏ; câu đã sửa: màu xanh lá (Figma 421:3560).
            text.setSpan(new ForegroundColorSpan(wrongColor), 0, originalEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new StrikethroughSpan(), 0, originalEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(arrowColor), originalEnd, originalEnd + arrow.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int correctedStart = originalEnd + arrow.length();
            text.setSpan(new ForegroundColorSpan(correctedColor), correctedStart, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            row.setText(text);
            container.addView(row);
        }
    }

    /** Tô hồng phần tiếng Anh trong ngoặc kép của câu gợi ý, giống Figma 421:3591. */
    @NonNull
    private CharSequence highlightQuotes(@NonNull String text) {
        SpannableString span = new SpannableString(text);
        int color = ContextCompat.getColor(requireContext(), R.color.accent_pink);
        int start = text.indexOf('"');
        while (start >= 0) {
            int end = text.indexOf('"', start + 1);
            if (end < 0) {
                break;
            }
            span.setSpan(new ForegroundColorSpan(color), start, end + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            start = text.indexOf('"', end + 1);
        }
        return span;
    }

    private void bindVocabulary(@NonNull ViewGroup container, @NonNull PracticeResult result) {
        container.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (String word : result.getVocabulary()) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_practice_vocab_chip, container, false);
            chip.setText(word);
            container.addView(chip);
        }
    }
}
