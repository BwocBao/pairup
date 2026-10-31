package com.pairup.push.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Gửi một thông báo đẩy tới các máy. Là interface để dễ thay: thật thì dùng Firebase (FirebasePushSender), chưa cấu hình thì bỏ qua
 * (NoopPushSender), test thì giữ lại để kiểm (CapturingPushSender trong thư mục test).
 */
public interface PushSender {

    /**
     * Gửi tin DỮ LIỆU (data message, không có phần hiển thị sẵn: app tự dựng giao diện, ví dụ màn cuộc gọi đến) tới từng mã trong {@code tokens}.
     *
     * @param urgent ưu tiên cao: đánh thức máy đang ngủ (Doze) ngay. Cuộc gọi đến cần cái này
     * @param ttl    quá thời gian này mà chưa giao được thì bỏ (cuộc gọi chỉ đổ chuông 60 giây, giao muộn thì vô nghĩa)
     * @param collapseKey khóa gộp (có thể null): các tin cùng khóa chưa kịp giao thì chỉ giữ tin MỚI NHẤT (máy tắt lâu rồi mở lên không nhận một loạt
     *                    thông báo cũ của cùng một cuộc trò chuyện). Hai khóa khác nhau thì không gộp
     * @return các mã mà Firebase báo KHÔNG CÒN DÙNG ĐƯỢC (app đã gỡ, mã đã đổi) để người gọi xóa khỏi CSDL
     */
    List<String> send(List<String> tokens, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey);

    /** Gửi không gộp (cuộc gọi). */
    default List<String> send(List<String> tokens, Map<String, String> data, boolean urgent, Duration ttl) {
        return send(tokens, data, urgent, ttl, null);
    }
}
