package com.pairup.push.repository;

import com.pairup.push.entity.DeviceToken;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Bảng device_token: mã thiết bị FCM của từng người. */
public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

    /**
     * Ghi mã của máy này cho {@code userId}. Mã đã có (cùng máy đăng nhập lại, hoặc đổi tài khoản trên máy) thì chuyển sang người này
     * và làm mới giờ. Gọi lặp lại vô hại; hai thiết bị gọi cùng lúc cũng không lỗi vì là một câu SQL duy nhất.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO device_token (user_id, fcm_token, platform) VALUES (:userId, :token, 'ANDROID') "
            + "ON CONFLICT (fcm_token) DO UPDATE SET user_id = EXCLUDED.user_id, updated_at = now()", nativeQuery = true)
    int upsert(@Param("userId") Long userId, @Param("token") String token);

    /** Chỉ giữ {@code keep} mã mới nhất của người này, xóa mã cũ (máy đã bỏ không dùng nữa nhưng chưa ai báo). */
    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM device_token WHERE user_id = :userId AND id NOT IN "
            + "(SELECT id FROM device_token WHERE user_id = :userId ORDER BY updated_at DESC, id DESC LIMIT :keep)", nativeQuery = true)
    int trimTo(@Param("userId") Long userId, @Param("keep") int keep);

    /** Xóa mã của máy này, chỉ khi nó đang thuộc về {@code userId} (không ai xóa được mã của người khác). */
    @Modifying(flushAutomatically = true)
    @Query("delete from DeviceToken d where d.userId = :userId and d.fcmToken = :token")
    int removeOf(@Param("userId") Long userId, @Param("token") String token);

    /** Xóa các mã mà Firebase báo không còn dùng được (app đã gỡ hoặc mã đã đổi). Chạy ở luồng gửi thông báo nên tự mở giao dịch. */
    @Transactional
    @Modifying(flushAutomatically = true)
    @Query("delete from DeviceToken d where d.fcmToken in :tokens")
    int removeAll(@Param("tokens") Collection<String> tokens);

    /** Mọi mã thiết bị của một người. */
    @Query("select d.fcmToken from DeviceToken d where d.userId = :userId")
    List<String> tokensOf(@Param("userId") Long userId);
}
