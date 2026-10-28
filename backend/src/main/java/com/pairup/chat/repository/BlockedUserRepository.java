package com.pairup.chat.repository;

import com.pairup.chat.entity.BlockedUser;
import com.pairup.chat.entity.BlockedUserId;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng blocked_user. */
public interface BlockedUserRepository extends JpaRepository<BlockedUser, BlockedUserId> {

    /** Chặn NẾU CHƯA chặn (đã chặn rồi thì không làm gì, không lỗi). Gọi lặp lại vô hại. */
    @Modifying
    @Query(value = "insert into blocked_user (blocker_id, blocked_id) values (:blocker, :blocked)"
            + " on conflict (blocker_id, blocked_id) do nothing", nativeQuery = true)
    int insertIfAbsent(@Param("blocker") Long blocker, @Param("blocked") Long blocked);

    /** Bỏ chặn. Chưa chặn mà gọi cũng không lỗi (trả 0). */
    @Modifying
    @Query(value = "delete from blocked_user where blocker_id = :blocker and blocked_id = :blocked", nativeQuery = true)
    int delete(@Param("blocker") Long blocker, @Param("blocked") Long blocked);

    /** Hai người này có người nào đang chặn người kia không (xét CẢ HAI chiều). */
    @Query(value = "select exists (select 1 from blocked_user where (blocker_id = :a and blocked_id = :b)"
            + " or (blocker_id = :b and blocked_id = :a))", nativeQuery = true)
    boolean existsBetween(@Param("a") Long a, @Param("b") Long b);

    /** Mọi quan hệ chặn giữa {@code me} và các người trong {@code peers} (cả hai chiều), để dựng danh sách bằng một truy vấn. */
    @Query("select b from BlockedUser b where (b.blockerId = :me and b.blockedId in :peers)"
            + " or (b.blockedId = :me and b.blockerId in :peers)")
    List<BlockedUser> findBetween(@Param("me") Long me, @Param("peers") Collection<Long> peers);
}
