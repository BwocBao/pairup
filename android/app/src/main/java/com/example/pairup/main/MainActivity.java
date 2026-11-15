package com.example.pairup.main;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.pairup.R;
import com.example.pairup.call.CallController;
import com.example.pairup.call.CallState;
import com.example.pairup.call.CallSummaryFragment;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.data.SettingsSync;
import com.example.pairup.match.MatchController;
import com.example.pairup.match.MatchNavigation;
import com.example.pairup.match.MatchState;
import com.example.pairup.network.ApiClient;
import com.example.pairup.push.PushTokens;
import com.example.pairup.core.BaseActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Activity duy nhất của màn hình chính: chứa NavHost (4 tab) + thanh điều hướng nổi.
 * 4 tab: Trang chủ - Tin nhắn - Thông báo - Hồ sơ (chỉ hiện icon).
 * Thanh điều hướng + nút "+" bị ẩn ở các màn phụ (Chỉnh sửa hồ sơ, Cài đặt).
 */
public class MainActivity extends BaseActivity {

    /** Extra của Intent từ thông báo đẩy: Bundle đối số của đoạn chat cần mở ({@code ChatFragment.argsFor}). */
    public static final String EXTRA_OPEN_CHAT = "openChat";
    /** Extra của Intent từ thông báo cuộc gọi đến: mã cuộc gọi (chuỗi) cần mở màn trả lời. */
    public static final String EXTRA_OPEN_CALL = "openCall";
    /** Extra của Intent từ thông báo "đang trong cuộc gọi": quay lại màn gọi đang diễn ra. */
    public static final String EXTRA_OPEN_CALL_SCREEN = "openCallScreen";

    private NavController navController;
    private Insets systemBarInsets = Insets.of(0, 0, 0, 0);
    private boolean fullBleed;
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });
    /** Việc chờ làm sau khi người dùng cấp quyền camera và micro (xem {@link #withCallPermissions}). */
    private Runnable afterCallPermissions;
    private final ActivityResultLauncher<String[]> callPermissions =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Runnable next = afterCallPermissions;
                afterCallPermissions = null;
                if (next != null && allCallPermissionsGranted()) {
                    next.run();
                } else if (next != null) {
                    Toast.makeText(this, R.string.call_permission_needed, Toast.LENGTH_LONG).show();
                }
            });
    private CallState.Phase lastCallPhase = CallState.Phase.IDLE;
    private MatchState.Phase lastMatchPhase = MatchState.Phase.IDLE;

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

        // Nút "+" mở màn Luyện với người (Figma 376:3710): chọn bộ lọc rồi ghép cặp thật với người lạ (MatchController). Đang trong buổi hoặc đang tìm thì FindPartnerFragment đi thẳng tới màn đó.
        findViewById(R.id.btn_create).setOnClickListener(v ->
                navController.navigate(R.id.findPartnerFragment));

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

        // Thông báo đẩy: xin quyền (Android 13+), báo server mã thiết bị của máy này, và mở đoạn chat nếu app được mở từ một thông báo
        requestNotificationPermission();
        PushTokens.register();
        observeCall();
        observeMatch();
        if (savedInstanceState == null) {
            handleIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** Chạy {@code action} sau khi đã có quyền camera và micro (xin nếu chưa có); bị từ chối thì báo và không chạy. */
    public void withCallPermissions(@NonNull Runnable action) {
        if (allCallPermissionsGranted()) {
            action.run();
            return;
        }
        afterCallPermissions = action;
        callPermissions.launch(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO});
    }

    private boolean allCallPermissionsGranted() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Hiện màn hình này trên màn hình khóa và bật sáng màn hình (cuộc gọi đến). Hai hàm của Activity chỉ có từ Android 8.1 (API 27);
     * Android 8.0 dùng cờ cửa sổ cũ (đã bị đánh dấu lỗi thời nhưng vẫn là cách duy nhất ở bản này).
     */
    @SuppressWarnings("deprecation")
    private void showOverLockScreen(boolean show) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show);
            setTurnScreenOn(show);
            return;
        }
        int flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON;
        if (show) {
            getWindow().addFlags(flags);
        } else {
            getWindow().clearFlags(flags);
        }
    }

    /**
     * Theo dõi cuộc gọi cho cả app: có cuộc gọi mới (đang gọi, có người gọi, hoặc vừa nhận) thì đưa người dùng tới màn gọi dù đang ở màn nào;
     * cuộc gọi kết thúc không thành khi người dùng không ở màn gọi thì báo bằng một dòng.
     */
    private void observeCall() {
        CallController controller = CallController.get();
        controller.state().observe(this, state -> {
            CallState.Phase phase = state.phase;
            if (phase == lastCallPhase) {
                return;
            }
            lastCallPhase = phase;
            boolean onCallScreen = navController != null && navController.getCurrentDestination() != null
                    && navController.getCurrentDestination().getId() == R.id.callFragment;
            if (phase == CallState.Phase.OUTGOING || phase == CallState.Phase.INCOMING || phase == CallState.Phase.CONNECTED) {
                // cuộc gọi đến hiện được cả trên màn hình khóa
                showOverLockScreen(phase == CallState.Phase.INCOMING);
                if (!onCallScreen && navController != null) {
                    navController.navigate(R.id.callFragment);
                }
            } else {
                showOverLockScreen(false);
                if (phase == CallState.Phase.ENDED && !onCallScreen) {
                    boolean normalEnd = state.endReason == CallState.EndReason.ENDED || state.endReason == CallState.EndReason.NONE;
                    if (normalEnd && state.acceptedAtMillis > 0 && navController != null) {
                        // Cuộc gọi đã nói chuyện xong trong lúc người dùng thu nhỏ sang màn khác: vẫn mở màn tổng kết (Figma 403:3699).
                        controller.dismiss();
                        CallSummaryFragment.open(navController, state);
                    } else {
                        String message = callEndMessage(state);
                        if (message != null) {
                            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            }
        });
        controller.messages().observe(this, event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /**
     * Theo dõi LUYỆN VỚI NGƯỜI cho cả ứng dụng (như {@link #observeCall} với cuộc gọi bạn bè): mỗi lần giai đoạn đổi thì {@link MatchNavigation#route} đưa người dùng tới đúng màn
     * (ghép được thì mở phòng, Next thì sang màn đang tìm, kết thúc thì mở màn kết thúc), dù họ đang ở màn nào. Chỉ phản ứng khi GIAI ĐOẠN đổi (trạng thái còn phát lại mỗi khi mic hoặc
     * camera đổi), nên người dùng thu nhỏ phòng sang màn khác thì không bị kéo về. Lời báo lỗi của {@link MatchController} (không tìm được, Next lỗi...) hiện thành Toast ở đây.
     */
    private void observeMatch() {
        MatchController controller = MatchController.get();
        controller.state().observe(this, state -> {
            MatchState.Phase phase = state.phase;
            if (phase == lastMatchPhase) {
                return;
            }
            MatchState.Phase before = lastMatchPhase;
            lastMatchPhase = phase;
            if (navController != null) {
                MatchNavigation.route(navController, state, before == MatchState.Phase.MATCHED);
            }
        });
        controller.messages().observe(this, event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Câu báo khi cuộc gọi kết thúc không bình thường (không ai nghe, lỡ cuộc, lỗi); kết thúc bình thường thì trả null để không hiện gì. */
    private String callEndMessage(CallState state) {
        switch (state.endReason) {
            case UNAVAILABLE:
                return getString(R.string.call_no_answer, state.peerName);
            case MISSED:
                return getString(R.string.call_missed);
            case ERROR:
                return state.errorMessage;
            default:
                return null;
        }
    }

    /**
     * Xử lý Intent mở app (từ thông báo đẩy, từ thông báo cuộc gọi đang diễn ra). Hai trường hợp về cuộc gọi: EXTRA_OPEN_CALL (chạm thông báo cuộc gọi đến, hỏi server rồi hiện
     * màn trả lời) và EXTRA_OPEN_CALL_SCREEN (quay lại màn gọi đang diễn ra). Mỗi extra được XÓA sau khi dùng để xoay màn hình hay mở lại không xử lý lần hai.
     * Chưa đăng nhập thì bỏ qua cả hai.
     */
    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String callId = intent.getStringExtra(EXTRA_OPEN_CALL);
        if (callId != null && ApiClient.get().hasSession()) {
            intent.removeExtra(EXTRA_OPEN_CALL);
            CallController.get().openIncoming(callId);
        } else if (intent.getBooleanExtra(EXTRA_OPEN_CALL_SCREEN, false) && ApiClient.get().hasSession()) {
            intent.removeExtra(EXTRA_OPEN_CALL_SCREEN);
            if (CallController.get().isActive() && navController != null && navController.getCurrentDestination() != null
                    && navController.getCurrentDestination().getId() != R.id.callFragment) {
                navController.navigate(R.id.callFragment);
            } else if (MatchController.get().state().getValue() != null && navController != null
                    && MatchController.get().state().getValue().phase == MatchState.Phase.MATCHED) {
                // thông báo "đang trong cuộc gọi" cũng được dịch vụ nền bật cho buổi luyện với người: quay lại phòng
                MatchNavigation.route(navController, MatchController.get().state().getValue(), false);
            }
        }
        openChatFromIntent(intent);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    /** Chạm thông báo đẩy: mở đúng đoạn chat, bấm Back về danh sách tin nhắn. Mỗi Intent chỉ xử lý một lần. */
    private void openChatFromIntent(Intent intent) {
        Bundle chat = intent == null ? null : intent.getBundleExtra(EXTRA_OPEN_CHAT);
        if (chat == null || navController == null || !ApiClient.get().hasSession()) {
            return;
        }
        intent.removeExtra(EXTRA_OPEN_CHAT);
        navController.navigate(R.id.messagesFragment);
        navController.navigate(R.id.chatThreadFragment, chat);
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
