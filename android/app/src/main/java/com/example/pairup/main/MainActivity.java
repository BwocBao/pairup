package com.example.pairup.main;

import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.pairup.R;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.data.SettingsSync;
import com.example.pairup.core.BaseActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Activity duy nhất của màn hình chính: chứa NavHost (4 tab) + thanh điều hướng nổi.
 * 4 tab: Trang chủ - Tin nhắn - Thông báo - Hồ sơ (chỉ hiện icon).
 * Thanh điều hướng + nút "+" bị ẩn ở các màn phụ (Chỉnh sửa hồ sơ, Cài đặt).
 */
public class MainActivity extends BaseActivity {

    private NavController navController;
    private Insets systemBarInsets = Insets.of(0, 0, 0, 0);
    private boolean fullBleed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        View root = findViewById(R.id.main);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            systemBarInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            applyRootPadding(v);
            return insets;
        });

        // Đã đăng nhập: lấy cài đặt từ server về máy (nhắc luyện tập, giọng gia sư AI, quyền riêng tư)
        new SettingsSync(this, new ProfileRepository()).pull();

        NavHostFragment navHostFragment = (NavHostFragment)
                getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
        if (navHostFragment == null) {
            return;
        }
        navController = navHostFragment.getNavController();

        BottomNavigationView bottomNavigation = findViewById(R.id.bottom_navigation);
        NavigationUI.setupWithNavController(bottomNavigation, navController);

        // BottomNavigationView tự cộng inset đáy của thanh hệ thống thành paddingBottom
        // (BottomNavigationView#applyWindowInsets). Root đã xử lý inset rồi, nên bar bị
        // cộng thêm lần nữa: paddingBottom > paddingTop -> nội dung bị đẩy lên khỏi tâm.
        // Ghi đè listener để bar không tự thêm padding nữa.
        bottomNavigation.setPadding(0, 0, 0, 0);
        ViewCompat.setOnApplyWindowInsetsListener(bottomNavigation, (v, insets) -> insets);

        // Nút "+" (btn_create) nằm trong bottom_bar_container nên ẩn/hiện theo thanh.
        View bottomBarContainer = findViewById(R.id.bottom_bar_container);

        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            boolean isTab = destination.getId() == R.id.homeFragment
                    || destination.getId() == R.id.messagesFragment
                    || destination.getId() == R.id.notificationsFragment
                    || destination.getId() == R.id.profileFragment;

            bottomBarContainer.setVisibility(isTab ? View.VISIBLE : View.GONE);

            // Màn gọi video phủ toàn màn hình (GIF nền chạy sau thanh trạng thái);
            // CallFragment tự thụt nội dung vào vùng an toàn.
            fullBleed = destination.getId() == R.id.callFragment;
            applyRootPadding(root);
        });

        // TODO: nút "+" chưa có tính năng (tạo phòng / bắt đầu trò chuyện) -> chờ backend.
    }

    /** Tab thường chừa vùng an toàn; màn gọi video tràn viền để nền GIF phủ hết. */
    private void applyRootPadding(@NonNull View root) {
        root.setPadding(
                fullBleed ? 0 : systemBarInsets.left,
                fullBleed ? 0 : systemBarInsets.top,
                fullBleed ? 0 : systemBarInsets.right,
                fullBleed ? 0 : systemBarInsets.bottom);
    }
}
