package com.example.pairup.match;

import androidx.annotation.NonNull;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import com.example.pairup.R;

/**
 * Đưa người dùng tới đúng màn của "Luyện với người" theo {@link MatchState#phase}. Dùng chung cho {@code MainActivity} (theo dõi trạng thái cả app, nên màn mở đúng dù người dùng
 * đang ở đâu) và {@link MatchRoomFragment} (khi màn phòng hiện lại mà buổi đã đổi giai đoạn).
 *
 * <p>Hàm {@link #route} KHÔNG làm gì thừa nếu đang ở đúng màn (điều kiện dựa vào màn hiện tại), nên gọi nhiều lần hay từ hai nơi cùng lúc đều an toàn.</p>
 * <ul>
 *   <li>MATCHED: mở phòng (bỏ các màn tìm và kết thúc đang nằm trong ngăn xếp).</li>
 *   <li>SEARCHING: đang ở phòng hoặc màn kết thúc (vừa bấm Next hoặc "Tìm bạn luyện khác") thì sang màn đang tìm.</li>
 *   <li>ENDED: {@code justEnded} (vừa kết thúc từ MATCHED) thì sang màn kết thúc, trừ khi đang ở màn gọi bạn bè.</li>
 *   <li>IDLE: đang ở phòng hoặc màn kết thúc thì đóng nó (đăng xuất, hết phiên).</li>
 * </ul>
 */
public final class MatchNavigation {

    private MatchNavigation() {
    }

    public static void route(@NonNull NavController nav, @NonNull MatchState state, boolean justEnded) {
        NavDestination destination = nav.getCurrentDestination();
        int current = destination == null ? 0 : destination.getId();
        switch (state.phase) {
            case MATCHED:
                if (current != R.id.matchRoomFragment && current != R.id.callFragment) {
                    popTransient(nav);
                    nav.navigate(R.id.matchRoomFragment);
                }
                break;
            case SEARCHING:
                if (current == R.id.matchRoomFragment || current == R.id.matchEndedFragment) {
                    nav.popBackStack(current, true);
                    nav.navigate(R.id.findingPartnerFragment);
                }
                break;
            case ENDED:
                if (justEnded && current != R.id.matchEndedFragment && current != R.id.callFragment) {
                    if (current == R.id.matchRoomFragment) {
                        nav.popBackStack(R.id.matchRoomFragment, true);
                    }
                    nav.navigate(R.id.matchEndedFragment);
                }
                break;
            case IDLE:
            default:
                if (current == R.id.matchRoomFragment || current == R.id.matchEndedFragment) {
                    nav.popBackStack(current, true);
                }
                break;
        }
    }

    /** Bỏ các màn chỉ có ý nghĩa lúc chưa vào phòng (chọn bộ lọc, đang tìm, kết thúc) khỏi ngăn xếp; không có thì không làm gì. */
    private static void popTransient(@NonNull NavController nav) {
        nav.popBackStack(R.id.findPartnerFragment, true);
        nav.popBackStack(R.id.findingPartnerFragment, true);
        nav.popBackStack(R.id.matchEndedFragment, true);
    }
}
