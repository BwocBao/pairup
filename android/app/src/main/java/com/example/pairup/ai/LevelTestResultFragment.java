package com.example.pairup.ai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

/**
 * Màn "Kết quả trình độ" - Figma 417:2689.
 *
 * <p>Đọc kết quả giả lập trong {@link LevelTestStore} (B1 - phát âm/ngữ pháp/từ vựng) rồi hiện
 * thẻ điểm. "OK" về Trang chủ, "Làm lại bài test" mở lại bài kiểm tra.</p>
 */
public class LevelTestResultFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_level_test_result, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        LevelTestResult result = LevelTestStore.last();
        ((TextView) view.findViewById(R.id.tv_level)).setText(result.getLevel());
        bindMetric(view, R.id.tv_pronunciation, R.id.pb_pronunciation, result.getPronunciation());
        bindMetric(view, R.id.tv_grammar, R.id.pb_grammar, result.getGrammar());
        bindMetric(view, R.id.tv_vocabulary, R.id.pb_vocabulary, result.getVocabulary());

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_ok).setOnClickListener(v ->
                navController.navigate(R.id.action_levelResult_to_home));
        view.findViewById(R.id.btn_retry_level).setOnClickListener(v -> {
            Bundle bundle = new Bundle();
            bundle.putString(PracticeFragment.ARG_MODE, PracticeFragment.MODE_LEVEL_TEST);
            navController.navigate(R.id.action_levelResult_to_test, bundle);
        });
    }

    private void bindMetric(@NonNull View view, int labelId, int progressId, int value) {
        ((TextView) view.findViewById(labelId)).setText(getString(R.string.level_test_percent, value));
        ((ProgressBar) view.findViewById(progressId)).setProgress(value);
    }
}
