package com.pairup.report.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bảng report (V12__media_status_report.sql). Chỉ phần GHI của người dùng ở bước này; quản trị viên đọc và xử lý ở Module 7.
 * Chèn kiểu "thêm nếu chưa có" theo chỉ mục duy nhất (một người báo cáo một phòng gọi / một cuộc trò chuyện một lần): bấm lặp lại hoặc hai máy cùng bấm
 * chỉ ra đúng một dòng, và lần sau trả danh sách rỗng để dịch vụ báo ALREADY_REPORTED.
 */
public interface ReportRepository extends JpaRepository<com.pairup.report.entity.Report, Long> {

    /** Báo cáo một phòng gọi. Trả mã báo cáo vừa tạo, hoặc danh sách rỗng nếu người này đã báo cáo phòng này rồi. */
    @Query(value = "INSERT INTO report (reporter_id, reported_id, call_session_id, reason, description) "
            + "VALUES (:reporter, :reported, :callSessionId, :reason, CAST(:description AS varchar)) "
            + "ON CONFLICT (reporter_id, call_session_id) WHERE call_session_id IS NOT NULL DO NOTHING RETURNING id", nativeQuery = true)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    List<Long> insertForSession(@Param("reporter") Long reporter, @Param("reported") Long reported, @Param("callSessionId") UUID callSessionId,
                                @Param("reason") String reason, @Param("description") String description);

    /** Đánh dấu báo cáo đang chờ chấm điểm AI (ai_status NONE -> PENDING), gọi cùng giao dịch với việc xếp report.triage. */
    @Query(value = "UPDATE report SET ai_status = 'PENDING' WHERE id = :id AND ai_status = 'NONE' RETURNING id", nativeQuery = true)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    List<Long> markTriagePending(@Param("id") Long id);

    /** Báo cáo một cuộc trò chuyện. Trả mã báo cáo vừa tạo, hoặc danh sách rỗng nếu người này đã báo cáo cuộc trò chuyện này rồi. */
    @Query(value = "INSERT INTO report (reporter_id, reported_id, conversation_id, reason, description) "
            + "VALUES (:reporter, :reported, :conversationId, :reason, CAST(:description AS varchar)) "
            + "ON CONFLICT (reporter_id, conversation_id) WHERE conversation_id IS NOT NULL DO NOTHING RETURNING id", nativeQuery = true)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    List<Long> insertForConversation(@Param("reporter") Long reporter, @Param("reported") Long reported, @Param("conversationId") Long conversationId,
                                     @Param("reason") String reason, @Param("description") String description);
}
