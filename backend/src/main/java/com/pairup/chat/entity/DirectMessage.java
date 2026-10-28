package com.pairup.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Một tin nhắn riêng (bảng "direct_message", V6__chat.sql). Dòng được TẠO bằng câu lệnh native "chèn nếu chưa có"
 * (xem DirectMessageRepository.insertIfAbsent) để gửi trùng không tạo tin thứ hai; lớp này dùng để ĐỌC.
 *
 * - id           : tăng dần theo thời gian ghi, nên "tin có id lớn hơn N" nghĩa là "tin mới hơn tin N". App dùng làm mốc lấy bù.
 * - clientMsgId  : mã do APP đặt cho mỗi tin trước khi gửi. Mạng chậm làm app gửi lại cùng mã thì server nhận ra là tin cũ.
 * - readAt       : lúc NGƯỜI NHẬN đọc; rỗng là chưa đọc.
 */
@Entity
@Table(name = "direct_message")
@Getter
@Setter
@NoArgsConstructor
public class DirectMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "sender_id", nullable = false)
    private Long senderId;

    @Column(nullable = false)
    private String content;

    @Column(name = "client_msg_id", nullable = false)
    private String clientMsgId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;
}
