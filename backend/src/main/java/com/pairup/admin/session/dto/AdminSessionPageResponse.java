package com.pairup.admin.session.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Một trang các phiên gần đây (buổi ghép cặp và cuộc gọi bạn bè). */
public record AdminSessionPageResponse(
        @Schema(description = "Các phiên của trang này, MỚI BẮT ĐẦU NHẤT Ở ĐẦU. Rỗng khi không có phiên nào khớp bộ lọc.")
        List<Item> items,
        @Schema(description = "Số trang hiện tại (bắt đầu từ 0).", example = "0")
        int page,
        @Schema(description = "Còn trang sau nữa không.", example = "false")
        boolean hasMore,
        @Schema(description = "Tổng số phiên khớp bộ lọc (mọi trang cộng lại).", example = "1")
        long total) {

    /** Một phiên. */
    public record Item(
            @Schema(description = "Mã phiên (UUID, luôn là chuỗi): mã buổi ghép cặp hoặc mã cuộc gọi.", example = "0c1b6c92-5a2e-4f41-9a3f-6d7a4c1c2f10")
            String id,
            @Schema(description = "Loại: `MATCH` (buổi ghép cặp với người lạ) hoặc `DIRECT` (cuộc gọi cho bạn bè).", allowableValues = {"MATCH", "DIRECT"}, example = "MATCH")
            String kind,
            @Schema(description = "Trạng thái. `MATCH`: `ACTIVE` hoặc `ENDED`. `DIRECT`: `RINGING`, `ACCEPTED` (đang gọi), `ENDED`, `REJECTED`, `EXPIRED`, `CANCELLED`, `BUSY`.",
                    example = "ENDED")
            String status,
            @Schema(description = "Lý do kết thúc buổi ghép cặp (`END`, `NEXT`, `DISCONNECT`, `BANNED`); null nếu đang diễn ra hoặc là cuộc gọi bạn bè.", nullable = true, example = "NEXT")
            String endReason,
            @Schema(description = "Chủ đề buổi ghép cặp; null nếu không có hoặc là cuộc gọi bạn bè.", nullable = true, example = "TRAVEL")
            String topic,
            @Schema(description = "Người tham gia thứ nhất (buổi ghép: người A; cuộc gọi: người gọi).")
            Participant first,
            @Schema(description = "Người tham gia thứ hai (buổi ghép: người B; cuộc gọi: người được gọi).")
            Participant second,
            @Schema(description = "Lúc bắt đầu (UTC): lúc ghép được (buổi ghép) hoặc lúc bắt đầu gọi (cuộc gọi).", example = "2026-11-06T14:00:00Z")
            Instant startedAt,
            @Schema(description = "Lúc kết thúc (UTC); null nếu chưa kết thúc.", nullable = true, example = "2026-11-06T14:10:00Z")
            Instant endedAt,
            @Schema(description = "Thời lượng nói chuyện thực tế (giây); null nếu chưa vào phòng gọi hoặc chưa kết thúc.", nullable = true, example = "600")
            Integer durationSeconds) {
    }

    /** Người tham gia một phiên. */
    public record Participant(
            @Schema(description = "Mã người dùng.", example = "42")
            Long id,
            @Schema(description = "Email.", example = "an.nguyen@gmail.com")
            String email,
            @Schema(description = "Tên hiển thị.", example = "Nguyễn An")
            String displayName) {
    }
}
