package com.pairup.match.dto;

import com.pairup.call.dto.RtcCredentialsResponse;
import com.pairup.chat.dto.PeerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** Một buổi luyện với người lạ theo góc nhìn của người đang hỏi: người kia, chủ đề trùng, khung chat và thông tin vào phòng gọi. */
public record MatchSessionResponse(
        @Schema(description = "Mã buổi luyện (dùng để kết thúc buổi, và để chống xử lý trùng khi nhận MATCH_FOUND hai lần).", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID sessionId,
        @Schema(description = "Trạng thái buổi: ACTIVE (đang nói chuyện) hoặc ENDED.", allowableValues = {"ACTIVE", "ENDED"}, example = "ACTIVE")
        String status,
        @Schema(description = "Chủ đề hai người cùng chọn (mã trong GET /api/topics). null nếu không có chủ đề chung.", nullable = true, example = "TRAVEL")
        String topic,
        @Schema(description = "NGƯỜI KIA trong buổi (để hiện tên và ảnh trên màn đang nói chuyện).")
        PeerResponse peer,
        @Schema(description = "Mã cuộc trò chuyện của hai người, ĐÃ CÓ NGAY KHI GHÉP XONG. Chat trong lúc gọi chính là chat riêng này (gửi qua /app/dm/send với mã này, "
                + "nhận ở /user/queue/dm), và vẫn còn sau khi buổi kết thúc. Cũng dùng cho Lưu bạn luyện (kết bạn) và chặn.", example = "12")
        Long conversationId,
        @Schema(description = "Lúc buổi bắt đầu.", example = "2026-11-01T09:30:00Z")
        Instant startedAt,
        @Schema(description = "Thông tin vào phòng gọi Agora của BẠN (App ID, phòng, uid, token mới ký). Chỉ có khi buổi còn ACTIVE.", nullable = true)
        RtcCredentialsResponse agora,
        @Schema(description = "Mic của NGƯỜI KIA đang bật (true), tắt (false), hoặc null nếu họ chưa báo lần nào. Dùng để khôi phục biểu tượng mic khi mở lại app; "
                + "đang trong buổi thì theo dõi bằng sự kiện PEER_MEDIA.", nullable = true, example = "true")
        Boolean peerMic,
        @Schema(description = "Camera của NGƯỜI KIA: true bật, false tắt, null chưa báo.", nullable = true, example = "false")
        Boolean peerCamera) {
}
