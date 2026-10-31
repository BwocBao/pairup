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
 * Phòng gọi trên SDK (bảng call_session, V9__call.sql và V10__match.sql). Có đúng một phòng cho mỗi cuộc gọi bạn bè đã được nhận và cho mỗi buổi ghép ngẫu nhiên.
 * {@code sdkChannel} là tên phòng Agora; hai máy cùng vào phòng này bằng token do server ký (xem RtcTokenProvider).
 * Chỉ ĐỌC từ Java, tạo và đóng bằng SQL trong CallSessionRepository.
 */
@Entity
@Table(name = "call_session")
@Getter
@NoArgsConstructor
public class CallSession {

    @Id
    private UUID id;

    /** DIRECT (gọi cho bạn); sau này thêm RANDOM (ghép ngẫu nhiên). */
    @Column(nullable = false)
    private String kind;

    /** Cuộc gọi bạn bè tạo ra phòng này; null nếu phòng thuộc buổi ghép ngẫu nhiên (khi đó {@code matchSessionId} có giá trị). */
    @Column(name = "direct_call_id")
    private UUID directCallId;

    /** Buổi ghép ngẫu nhiên tạo ra phòng này; null nếu là cuộc gọi bạn bè. */
    @Column(name = "match_session_id")
    private UUID matchSessionId;

    /** Tên phòng trên SDK (duy nhất, không đoán được). */
    @Column(name = "sdk_channel", nullable = false)
    private String sdkChannel;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    /** Mic / camera của người A và người B của buổi ghép (a = user_a_id, b = user_b_id). null = người đó chưa báo lần nào. Chỉ dùng cho phòng ghép ngẫu nhiên. */
    @Column(name = "a_mic")
    private Boolean aMic;

    @Column(name = "a_cam")
    private Boolean aCam;

    @Column(name = "b_mic")
    private Boolean bMic;

    @Column(name = "b_cam")
    private Boolean bCam;
}
