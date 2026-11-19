package com.pairup.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Một báo cáo người dùng (bảng report, V12). Chỉ ĐỌC từ Java: tạo bằng SQL "thêm nếu chưa có" trong ReportRepository.
 * Các cột ai_* do ReportTriageWorker điền (chấm điểm độc hại bằng ml-service, khi pairup.ml.mode=http) và handled_* do quản trị viên xử lý (Module 7).
 */
@Entity
@Table(name = "report")
@Getter
@NoArgsConstructor
public class Report {

    @Id
    private Long id;

    @Column(name = "reporter_id", nullable = false)
    private Long reporterId;

    @Column(name = "reported_id", nullable = false)
    private Long reportedId;

    /** Phòng gọi bị báo cáo; null nếu báo cáo nhắm vào một cuộc trò chuyện. */
    @Column(name = "call_session_id")
    private UUID callSessionId;

    /** Cuộc trò chuyện bị báo cáo; null nếu báo cáo nhắm vào một phòng gọi. */
    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(nullable = false)
    private String reason;

    private String description;

    /** PENDING, RESOLVED hoặc IGNORED. */
    @Column(nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
