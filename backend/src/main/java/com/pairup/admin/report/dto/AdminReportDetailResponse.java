package com.pairup.admin.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Chi tiết một báo cáo: bản thân báo cáo, buổi ghép cặp liên quan, đoạn chat để admin đọc, và các báo cáo khác nhắm vào cùng người. */
public record AdminReportDetailResponse(
        @Schema(description = "Báo cáo (cùng nội dung như một dòng trong danh sách).")
        AdminReportSummaryResponse report,
        @Schema(description = "Buổi ghép cặp bị báo cáo; null nếu báo cáo nhắm vào một cuộc trò chuyện.", nullable = true)
        Session session,
        @Schema(description = "Mã cuộc trò chuyện của đoạn chat bên dưới; null nếu hai người chưa nhắn tin với nhau.", nullable = true, example = "7")
        Long conversationId,
        @Schema(description = "Đoạn chat giữa hai người, CŨ ĐẾN MỚI, chỉ lấy đến lúc gửi báo cáo (điều người báo cáo đã thấy), tối đa 200 tin gần nhất. "
                + "Rỗng nếu chưa nhắn gì.")
        List<Message> transcript,
        @Schema(description = "true nếu đoạn chat dài hơn 200 tin và các tin cũ hơn đã bị cắt.", example = "false")
        boolean transcriptTruncated,
        @Schema(description = "Tối đa 20 báo cáo KHÁC cùng nhắm vào người bị báo cáo này, mới nhất trước.")
        List<Related> related) {

    /** Thông tin buổi ghép cặp. */
    public record Session(
            @Schema(description = "Mã buổi ghép cặp.", example = "0c1b6c92-5a2e-4f41-9a3f-6d7a4c1c2f10")
            UUID matchSessionId,
            @Schema(description = "Chủ đề buổi luyện; null nếu không có.", nullable = true, example = "TRAVEL")
            String topic,
            @Schema(description = "`ACTIVE` hoặc `ENDED`.", allowableValues = {"ACTIVE", "ENDED"}, example = "ENDED")
            String status,
            @Schema(description = "Lý do kết thúc (ví dụ `NEXT`, `BANNED`); null nếu đang diễn ra.", nullable = true, example = "NEXT")
            String endReason,
            @Schema(description = "Lúc bắt đầu (UTC).", example = "2026-11-06T14:00:00Z")
            Instant startedAt,
            @Schema(description = "Lúc kết thúc (UTC); null nếu đang diễn ra.", nullable = true, example = "2026-11-06T14:10:00Z")
            Instant endedAt,
            @Schema(description = "Thời lượng nói chuyện thực tế (giây); null nếu chưa có.", nullable = true, example = "600")
            Integer durationSeconds) {
    }

    /** Một tin nhắn trong đoạn chat. */
    public record Message(
            @Schema(description = "Mã tin nhắn.", example = "301")
            Long id,
            @Schema(description = "Mã người gửi.", example = "42")
            Long senderId,
            @Schema(description = "Người gửi là ai trong báo cáo này: `REPORTER` (người báo cáo) hoặc `REPORTED` (người bị báo cáo).",
                    allowableValues = {"REPORTER", "REPORTED"}, example = "REPORTED")
            String role,
            @Schema(description = "Nội dung tin hiện tại (bản đã sửa nếu có). Rỗng với tin ảnh, và với tin đã thu hồi mà người gửi đã xóa thật trước khi bị báo cáo.", example = "...")
            String content,
            @Schema(description = "Lúc gửi (UTC).", example = "2026-11-06T14:20:00Z")
            Instant createdAt,
            @Schema(description = "`TEXT` (tin chữ) hoặc `IMAGE` (tin ảnh, xem `imageUrl`).", allowableValues = {"TEXT", "IMAGE"}, example = "TEXT")
            String type,
            @Schema(description = "Đường dẫn ảnh của tin `IMAGE`. null với tin chữ, hoặc tin ảnh đã bị người gửi thu hồi và xóa thật trước khi bị báo cáo.", nullable = true,
                    example = "https://res.cloudinary.com/demo/image/upload/v1730000000/pairup/chat/7/9f1c.jpg")
            String imageUrl,
            @Schema(description = "Lúc người gửi sửa tin gần nhất (UTC); null nếu chưa sửa. Tin đã sửa thì xem thêm `originalContent`.", nullable = true, example = "2026-11-06T14:25:00Z")
            Instant editedAt,
            @Schema(description = "Nội dung ban đầu trước lần sửa đầu tiên; null nếu chưa sửa. Người dùng không thấy bản này, chỉ admin: để đối chiếu khi người gửi sửa tin sau khi bị báo cáo.", nullable = true)
            String originalContent,
            @Schema(description = "`true` nếu người gửi đã thu hồi tin. Nếu người kia đã báo cáo người gửi trước khi thu hồi thì nội dung và ảnh vẫn được giữ lại cho admin (hiện ở `content`, `imageUrl`); "
                    + "nếu không thì đã xóa thật và hai trường đó rỗng.", example = "false")
            boolean deleted) {
    }

    /** Tóm tắt một báo cáo khác nhắm vào cùng người. */
    public record Related(
            @Schema(description = "Mã báo cáo.", example = "9")
            Long id,
            @Schema(description = "Mã người báo cáo.", example = "17")
            Long reporterId,
            @Schema(description = "Tên người báo cáo.", example = "Trần Bình")
            String reporterName,
            @Schema(description = "Lý do.", allowableValues = {"INSULT", "HARASSMENT", "SPAM", "OTHER"}, example = "SPAM")
            String reason,
            @Schema(description = "Trạng thái xử lý.", allowableValues = {"PENDING", "RESOLVED", "IGNORED"}, example = "RESOLVED")
            String status,
            @Schema(description = "Lúc gửi (UTC).", example = "2026-11-05T09:00:00Z")
            Instant createdAt) {
    }
}
