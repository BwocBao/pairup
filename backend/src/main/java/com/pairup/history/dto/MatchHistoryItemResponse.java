package com.pairup.history.dto;

import com.pairup.chat.dto.PeerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** Một buổi luyện với người đã kết thúc, trong màn Lịch sử luyện tập. */
public record MatchHistoryItemResponse(
        @Schema(description = "Mã buổi luyện.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID sessionId,
        @Schema(description = "Người đã luyện cùng (tên và ảnh).")
        PeerResponse peer,
        @Schema(description = "Chủ đề hai người cùng chọn (mã trong GET /api/topics); null nếu không có chủ đề chung.", nullable = true, example = "TRAVEL")
        String topic,
        @Schema(description = "Lúc buổi bắt đầu (UTC).", example = "2026-11-06T14:00:00Z")
        Instant startedAt,
        @Schema(description = "Lúc buổi kết thúc (UTC).", example = "2026-11-06T14:12:30Z")
        Instant endedAt,
        @Schema(description = "Thời lượng nói chuyện thật, tính bằng giây (từ lúc vào phòng gọi); null nếu không đo được.", nullable = true, example = "750")
        Integer durationSeconds,
        @Schema(description = "Vì sao buổi kết thúc: `END` (một bên bấm kết thúc), `NEXT` (một bên bấm Next), `DISCONNECT` (mất kết nối quá lâu) hoặc `BANNED`.",
                example = "END")
        String endReason,
        @Schema(description = "Mã cuộc trò chuyện của hai người (mở đoạn chat, kết bạn, gọi lại). null chỉ khi dữ liệu cũ bị xóa.", nullable = true, example = "12")
        Long conversationId,
        @Schema(description = "Trạng thái bạn bè hiện tại với người này: `NONE`, `REQUEST_SENT`, `REQUEST_RECEIVED` hoặc `FRIENDS`. Dùng để chọn nút "
                + "(\"Kết bạn\" hay \"Mời luyện lại\"). null nếu không có cuộc trò chuyện.", nullable = true, example = "NONE")
        String friendStatus,
        @Schema(description = "Đánh giá của CHÍNH MÌNH về buổi này: `1` (👍), `-1` (👎) hoặc null nếu chưa đánh giá.", nullable = true, example = "1")
        Integer myRating) {
}
