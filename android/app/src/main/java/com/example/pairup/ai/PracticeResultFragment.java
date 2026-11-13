package com.example.pairup.ai;

import android.os.Bundle;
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
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

/**
 * Màn "Nhận xét buổi luyện" - Figma 421:3480.
 *
 * <p>Đọc kết quả đã lưu trong {@link PracticeStore} (tạm thời, chưa có backend): điểm, số
 * từ/phút, lỗi cần sửa, từ vựng mới và gợi ý. "Luyện lại" mở lại đúng chủ đề; "Về trang
 * chủ" quay về tab Trang chủ.</p>
 */
public class PracticeResultFragment extends Fragment {

    public static final String ARG_TOPIC_ID = "topicId";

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
        String topicId = args == null ? null : args.getString(ARG_TOPIC_ID);
        PracticeTopic topic = PracticeTopics.getOrDefault(topicId);
        PracticeResult result = PracticeStore.find(topicId);
        if (result == null) {
            result = PracticeStore.last();
        }
        if (result == null) {
            result = PracticeResult.from(new PracticeSession(topic));
        }

        TextView topicName = view.findViewById(R.id.tv_topic_name);
        TextView score = view.findViewById(R.id.tv_score);
        TextView scoreLabel = view.findViewById(R.id.tv_score_label);
        TextView stats = view.findViewById(R.id.tv_stats);
        TextView tip = view.findViewById(R.id.tv_tip);
        LinearLayout errors = view.findViewById(R.id.ll_errors);
        ViewGroup vocab = view.findViewById(R.id.ll_vocab);

        topicName.setText(result.getTopicName());
        score.setText(String.valueOf(result.getScore()));
        scoreLabel.setText(scoreLabel(result.getScore()));
        stats.setText(getString(R.string.practice_result_stats,
                result.getWordsPerMinute(), result.getMistakes(), result.getNewWords()));
        tip.setText(highlightQuotes(getString(R.string.practice_result_tip, result.getTip())));
        PracticeScoreRingView ring = view.findViewById(R.id.ring_score);
        ring.setScore(result.getScore());

        bindErrors(errors, result);
        bindVocabulary(vocab, result);

        NavController navController = NavHostFragment.findNavController(this);
        AppCompatButton again = view.findViewById(R.id.btn_again);
        again.setOnClickListener(v -> {
            Bundle bundle = new Bundle();
            bundle.putString(PracticeFragment.ARG_TOPIC_ID, topic.getId());
            navController.navigate(R.id.action_result_to_practice, bundle);
        });
        view.findViewById(R.id.btn_home).setOnClickListener(v ->
                navController.navigate(R.id.action_result_to_home));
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
