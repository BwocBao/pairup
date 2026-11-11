package com.example.pairup.match;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

import java.io.IOException;

/**
 * Màn Đang tìm bạn luyện - Figma 379:2040.
 *
 * <p>Chỉ dựng giao diện chờ ghép cặp: nền GIF động giống màn chờ gọi video, hiển thị lại lựa chọn
 * ở màn trước và nút hủy. Chưa gọi API ghép cặp.
 */
public class FindingPartnerFragment extends Fragment {

    private AnimatedImageDrawable animatedBackdrop;
    private AnimatorSet kenBurns;

    public FindingPartnerFragment() {
        super(R.layout.fragment_finding_partner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        String level = args != null ? args.getString("level", "B1") : "B1";
        String range = args != null
                ? args.getString("range", getString(R.string.find_partner_range_same))
                : getString(R.string.find_partner_range_same);
        String topics = args != null ? args.getString("topics", "") : "";

        ((TextView) view.findViewById(R.id.tv_finding_summary))
                .setText(getString(R.string.finding_partner_subtitle, level, range, topics));

        setupBackdrop(view);

        view.findViewById(R.id.btn_cancel).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());
    }

    @Override
    public void onDestroyView() {
        stopBackdropAnimation();
        super.onDestroyView();
    }

    // ------------------------------------------------------------------ nền động

    /** Nền GIF (API 28+) hoặc khung hình đầu (API 26-27) + Ken Burns chạy chậm. */
    private void setupBackdrop(@NonNull View view) {
        ImageView backdrop = view.findViewById(R.id.iv_finding_backdrop);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(
                        requireContext().getResources(), R.drawable.img_call_backdrop);
                Drawable drawable = ImageDecoder.decodeDrawable(source);
                if (drawable instanceof AnimatedImageDrawable) {
                    animatedBackdrop = (AnimatedImageDrawable) drawable;
                    animatedBackdrop.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    backdrop.setImageDrawable(animatedBackdrop);
                    animatedBackdrop.start();
                } else {
                    backdrop.setImageDrawable(drawable);
                }
            } catch (IOException e) {
                backdrop.setImageResource(R.drawable.img_call_backdrop);
            }
        } else {
            backdrop.setImageResource(R.drawable.img_call_backdrop);
        }

        startKenBurns(backdrop);
    }

    private void startKenBurns(@NonNull ImageView backdrop) {
        // Bắt đầu ở 1.12 để ảnh luôn phủ kín màn hình kể cả khi dịch chuyển.
        ObjectAnimator zoomX = ObjectAnimator.ofFloat(backdrop, View.SCALE_X, 1.12f, 1.24f);
        ObjectAnimator zoomY = ObjectAnimator.ofFloat(backdrop, View.SCALE_Y, 1.12f, 1.24f);
        ObjectAnimator panX = ObjectAnimator.ofFloat(backdrop, View.TRANSLATION_X, -12f, 12f);
        ObjectAnimator panY = ObjectAnimator.ofFloat(backdrop, View.TRANSLATION_Y, 8f, -8f);

        ObjectAnimator[] animators = {zoomX, zoomY, panX, panY};
        for (ObjectAnimator animator : animators) {
            animator.setDuration(14_000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.REVERSE);
            animator.setInterpolator(new LinearInterpolator());
        }

        kenBurns = new AnimatorSet();
        kenBurns.playTogether(animators);
        kenBurns.start();
    }

    private void stopBackdropAnimation() {
        if (kenBurns != null) {
            kenBurns.cancel();
            kenBurns = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedBackdrop != null) {
            animatedBackdrop.stop();
        }
    }
}
