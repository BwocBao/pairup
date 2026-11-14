package com.example.pairup.ai;

import android.animation.ValueAnimator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

/**
 * Màn "Đang phân tích..." - Figma 417:2614.
 *
 * <p>Hiện các vòng tròn đồng tâm toả ra quanh biểu tượng não, chạy thanh tiến độ rồi tự mở
 * màn kết quả. Hiện chờ cố định vài giây vì chưa có backend; khi có API chỉ cần thay bằng
 * lời gọi thật.</p>
 */
public class LevelTestAnalyzingFragment extends Fragment {

    /** Thời gian giả lập chờ AI phân tích (ms). */
    private static final long ANALYZE_DURATION_MS = 2800L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    @Nullable
    private PulseRingsView pulse;
    @Nullable
    private ValueAnimator progressAnimator;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_level_test_analyzing, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        pulse = view.findViewById(R.id.pulse_brain);
        pulse.start();

        ProgressBar progress = view.findViewById(R.id.pb_analyzing);
        progressAnimator = ValueAnimator.ofInt(0, 100);
        progressAnimator.setDuration(ANALYZE_DURATION_MS - 300L);
        progressAnimator.addUpdateListener(animation ->
                progress.setProgress((int) animation.getAnimatedValue()));
        progressAnimator.start();

        handler.postDelayed(this::openResult, ANALYZE_DURATION_MS);
    }

    private void openResult() {
        if (!isAdded()) {
            return;
        }
        NavController navController = NavHostFragment.findNavController(this);
        navController.navigate(R.id.action_levelAnalyzing_to_levelResult);
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        if (progressAnimator != null) {
            progressAnimator.cancel();
            progressAnimator = null;
        }
        if (pulse != null) {
            pulse.stop();
            pulse = null;
        }
        super.onDestroyView();
    }
}
