package com.pairup.call.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Một lời mời gọi (bảng direct_call, V9__call.sql): {@code callerId} gọi {@code calleeId} trong một cuộc trò chuyện.
 *
 * Chỉ ĐỌC từ Java. Dòng được tạo và đổi trạng thái bằng các câu SQL có điều kiện trong DirectCallRepository (ví dụ "chuyển RINGING thành
 * ACCEPTED NẾU còn RINGING và chưa hết hạn"), để khi nhiều việc xảy ra cùng lúc (nhận, hủy, hết hạn) đúng MỘT việc thắng.
 *
 * Trạng thái: RINGING (đang đổ chuông), ACCEPTED (đang gọi), ENDED (đã kết thúc sau khi nhận), REJECTED (người nhận từ chối),
 * CANCELLED (người gọi hủy), EXPIRED (hết 60 giây), BUSY (người nhận đang ở cuộc gọi khác, không đổ chuông).
 */
@Entity
@Table(name = "direct_call")
@Getter
@NoArgsConstructor
public class DirectCall {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "caller_id", nullable = false)
    private Long callerId;

    @Column(name = "callee_id", nullable = false)
    private Long calleeId;

    @Column(nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Hết hạn đổ chuông (created_at + 60 giây). */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** Lúc người nhận bấm nhận; mốc bắt đầu tính phút luyện. */
    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    public boolean isParticipant(Long userId) {
        return userId != null && (userId.equals(callerId) || userId.equals(calleeId));
    }

    /** Id của người còn lại (không phải {@code me}). Chỉ gọi khi {@code me} là một trong hai người. */
    public Long peerOf(Long me) {
        return me.equals(callerId) ? calleeId : callerId;
    }
}
