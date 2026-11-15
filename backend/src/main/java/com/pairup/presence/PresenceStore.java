package com.pairup.presence;

/**
 * Nơi hỏi "người này đang có kết nối không". Tách thành giao diện riêng để phần còn lại của code (trạng thái online, đếm bạn online) không biết dữ liệu nằm ở đâu.
 * Hiện chỉ có {@link RegistryPresenceStore} đọc từ sổ kết nối WebSocket trong RAM của MỘT máy chủ. Khi chạy nhiều bản backend thì viết thêm một bản dùng Redis
 * (khóa presence:{userId} có hạn sống) và thay vào đây, không phải sửa nơi dùng. Lưu ý: chạy nhiều bản còn cần chuyển cả tầng WebSocket (bộ phát tin) sang bộ trung chuyển
 * dùng chung, chỉ đổi riêng trạng thái online thì chưa đủ.
 */
public interface PresenceStore {

    /** Người này đang có ít nhất một kết nối WebSocket đã đăng nhập không (chưa tính công tắc riêng tư). */
    boolean isOnline(Long userId);
}
