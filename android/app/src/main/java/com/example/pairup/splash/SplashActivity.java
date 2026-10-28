
package com.example.pairup.splash;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import com.example.pairup.R;
import com.example.pairup.auth.login.LoginActivity;
import com.example.pairup.main.MainActivity;
import com.example.pairup.network.ApiClient;


public class SplashActivity extends AppCompatActivity {

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private ValueAnimator progressAnimator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Nền splash trải hết màn hình (kể cả dưới system bar) để khung
        // 420x912 của Figma ánh xạ đúng vào toàn bộ màn hình.
        // Từ API 35 trở đi đây là hành vi mặc định, nhưng bật tường minh để
        // các bản Android cũ cũng giống nhau.
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

        setContentView(R.layout.activity_splash);

        TextView status = findViewById(R.id.tvLoadingStatus);
        ProgressBar progress = findViewById(R.id.progressLoading);

        // Bóng đổ dưới wordmark (Figma DROP_SHADOW #DB5798CC blur 16).
        // android:shadowRadius chỉ nhận giá trị px nên bán kính lấy từ dimen (dp)
        // rồi quy đổi theo density của màn hình.
        TextView brand = findViewById(R.id.tvBrand);
        brand.setShadowLayer(
                getResources().getDimension(R.dimen.splash_wordmark_shadow_radius),
                0f,
                0f,
                getColor(R.color.logo_shadow)
        );

        // Trạng thái ban đầu
        status.setText(R.string.splash_loading);
        progress.setMax(100);
        progress.setProgress(0);

        // Tạo animation từ 0 đến 100
        progressAnimator = ValueAnimator.ofInt(0, 100);
        progressAnimator.setDuration(1800);
        progressAnimator.setInterpolator(
                new LinearInterpolator()
        );

        // Cập nhật thanh progress theo animation
        progressAnimator.addUpdateListener(animation -> {
            int value = (int) animation.getAnimatedValue();
            progress.setProgress(value);
        });

        // Xử lý khi animation hoàn tất
        progressAnimator.addListener(
                new AnimatorListenerAdapter() {

                    private boolean cancelled = false;

                    @Override
                    public void onAnimationCancel(
                            Animator animation) {
                        cancelled = true;
                    }

                    @Override
                    public void onAnimationEnd(
                            Animator animation) {

                        if (cancelled
                                || isFinishing()
                                || isDestroyed()) {
                            return;
                        }

                        // Trạng thái 100%
                        status.setText(R.string.splash_ready);
                        progress.setProgress(100);

                        // Giữ màn hình Ready một chút
                        handler.postDelayed(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            // Đã có token trên máy thì vào thẳng app, chưa có thì về Đăng nhập.
                            Class<?> nextScreen = ApiClient.get().hasSession()
                                    ? MainActivity.class
                                    : LoginActivity.class;
                            Intent intent = new Intent(SplashActivity.this, nextScreen);

                            startActivity(intent);
                            finish();

                        }, 450);
                    }
                }
        );

        progressAnimator.start();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);

        if (progressAnimator != null) {
            progressAnimator.cancel();
        }

        super.onDestroy();
    }
}
