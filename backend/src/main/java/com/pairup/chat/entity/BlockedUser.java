package com.pairup.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * "{@code blockerId} đang chặn {@code blockedId}" (bảng blocked_user, V6__chat.sql). Một chiều: A chặn B không có nghĩa B chặn A.
 * Khi kiểm tra có được nhắn tin không thì xét CẢ HAI chiều (BlockedUserRepository.existsBetween). Chặn không xóa tin nhắn cũ
 * và không đổi quan hệ bạn bè, chỉ khóa nhắn tin và gọi.
 */
@Entity
@Table(name = "blocked_user")
@IdClass(BlockedUserId.class)
@Getter
@NoArgsConstructor
public class BlockedUser {

    @Id
    @Column(name = "blocker_id")
    private Long blockerId;

    @Id
    @Column(name = "blocked_id")
    private Long blockedId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
