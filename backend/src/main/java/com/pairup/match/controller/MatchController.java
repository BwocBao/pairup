package com.pairup.match.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.match.dto.MatchPreferencesRequest;
import com.pairup.match.dto.MediaStatusRequest;
import com.pairup.match.dto.RatingRequest;
import com.pairup.match.dto.MatchPreferencesResponse;
import com.pairup.match.dto.MatchStateResponse;
import com.pairup.match.dto.SessionSummaryResponse;
import com.pairup.match.dto.TopicResponse;
import com.pairup.match.service.MatchPreferenceService;
import com.pairup.match.service.MatchService;
import com.pairup.match.service.MatchTopicService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API "Luyện với người" (ghép cặp ngẫu nhiên). Hành động đi qua REST; kết quả bất đồng bộ (đã tìm được người, người kia rớt mạng, buổi kết thúc)
 * được đẩy qua WebSocket /user/queue/match và /user/queue/session (xem docs/websocket.md mục 13).
 *
 * Đường dẫn                                       Mô tả
 * POST /api/match/join                             bấm tìm bạn luyện
 * POST /api/match/leave                            hủy tìm
 * GET  /api/match/current                          hỏi lại trạng thái (đang chờ / đang trong buổi), xin token mới
 * POST /api/match/sessions/{sessionId}/next        kết thúc buổi và tìm người khác
 * POST /api/match/sessions/{sessionId}/end         kết thúc buổi
 * PUT  /api/match/sessions/{sessionId}/status      báo bật/tắt mic, camera của mình
 * POST /api/match/sessions/{sessionId}/rating      đánh giá 👍/👎 sau buổi
 * GET/PUT /api/match/preferences                   bộ lọc trình độ và chủ đề
 * GET  /api/topics                                 danh sách chủ đề
 */
@Tag(name = "9. Luyện với người (ghép cặp)")
@RestController
@RequestMapping("/api")
public class MatchController {

    private final MatchService matchService;
    private final MatchPreferenceService preferenceService;
    private final MatchTopicService topicService;

    public MatchController(MatchService matchService, MatchPreferenceService preferenceService, MatchTopicService topicService) {
        this.matchService = matchService;
        this.preferenceService = preferenceService;
        this.topicService = topicService;
    }

    @Operation(summary = "Bấm tìm bạn luyện", description = """
            **Khi nào gọi:** người dùng bấm "Bắt đầu" ở màn Luyện với người. Cần `Authorization: Bearer`. App phải đã **nối WebSocket** (để nhận `MATCH_FOUND`).

            **Kết quả** (`status`):
            - `MATCHED`: đã có người hợp ngay, `session.agora` chứa thông tin vào phòng gọi: vào phòng luôn.
            - `WAITING`: đã vào hàng đợi. Hiện "Đang tìm bạn luyện..." (đếm từ `waitingSince`) và chờ sự kiện `MATCH_FOUND` ở kênh `/user/queue/match`.
              Mất kết nối WebSocket quá khoảng 10 giây thì bị rút khỏi hàng đợi.

            Ghép theo **bộ lọc đang lưu** (`/api/match/preferences`) tại lúc bấm: trình độ phải hợp **hai chiều**, không chặn nhau, chưa từng luyện với nhau; chủ đề trùng được ưu tiên
            và sẽ được nới nếu chờ lâu. Bấm lặp lại vô hại (đang chờ thì vẫn `WAITING`, đã được ghép thì trả `MATCHED`).
            """)
    @ApiResponse(responseCode = "200", description = "Trạng thái sau khi bấm: `WAITING` (đang chờ) hoặc `MATCHED` (đã có người, kèm `session` và `agora`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "409", description = "`ALREADY_IN_CALL`: bạn đang trong một cuộc gọi với bạn bè, kết thúc cuộc gọi trước.")
    @ApiResponse(responseCode = "503", description = "`CALL_NOT_CONFIGURED`: máy chủ chưa cấu hình dịch vụ gọi video (thiếu `AGORA_APP_ID`).")
    @PostMapping("/match/join")
    public MatchStateResponse join(@AuthenticationPrincipal AuthPrincipal principal) {
        return matchService.join(principal.userId());
    }

    @Operation(summary = "Hủy tìm bạn luyện", description = """
            **Khi nào gọi:** người dùng bấm "Hủy" khi đang chờ ghép. Cần `Authorization: Bearer`.

            **Kết quả:** trạng thái hiện tại. Thường là `IDLE`. Nếu đúng lúc đó đã được ghép thì trả `MATCHED` kèm `agora` (đừng bỏ qua: người kia đang chờ bạn trong phòng).
            Hủy khi không chờ cũng không lỗi.
            """)
    @ApiResponse(responseCode = "200", description = "Trạng thái sau khi hủy: `IDLE`, hoặc `MATCHED` nếu vừa được ghép.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PostMapping("/match/leave")
    public MatchStateResponse leave(@AuthenticationPrincipal AuthPrincipal principal) {
        return matchService.leave(principal.userId());
    }

    @Operation(summary = "Hỏi lại trạng thái ghép cặp / xin token mới", description = """
            **Khi nào gọi:**
            - App mở lại hoặc vừa nối lại mạng: biết mình đang chờ, đang trong buổi, hay rảnh để hiện đúng màn hình.
            - Không nhận được `MATCH_FOUND` (mất WebSocket): hỏi để lấy `session.agora` và vào phòng.
            - Token sắp hết hạn (`session.agora.expiresAt`, khoảng 1 giờ): gọi lại để lấy token mới rồi đưa cho `RtcEngine.renewToken`.

            Cần `Authorization: Bearer`. `status` là `IDLE`, `WAITING` (kèm `waitingSince`) hoặc `MATCHED` (kèm `session`).
            """)
    @ApiResponse(responseCode = "200", description = "Trạng thái hiện tại: `IDLE`, `WAITING` hoặc `MATCHED` (kèm `session` và token mới).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping("/match/current")
    public MatchStateResponse current(@AuthenticationPrincipal AuthPrincipal principal) {
        return matchService.current(principal.userId());
    }

    @Operation(summary = "Kết thúc buổi luyện và tìm người khác (Next)", description = """
            **Khi nào gọi:** người dùng bấm "Next" khi đang nói chuyện. Cần `Authorization: Bearer`.

            **Kết quả:** buổi hiện tại kết thúc với lý do `NEXT` (người kia nhận `SESSION_ENDED`, `byPeer` = true), rồi bạn vào hàng đợi như `POST /api/match/join`
            và nhận trạng thái `WAITING` hoặc `MATCHED`. Phút luyện của buổi vừa rồi tự cộng cho cả hai nếu từ 30 giây trở lên.
            Nếu buổi đã kết thúc rồi (người kia bấm trước) thì bạn vẫn vào hàng đợi.
            """)
    @ApiResponse(responseCode = "200", description = "Trạng thái sau khi vào hàng đợi lại: `WAITING` hoặc `MATCHED`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`ALREADY_IN_CALL`: bạn đang trong một cuộc gọi với bạn bè.")
    @PostMapping("/match/sessions/{sessionId}/next")
    public MatchStateResponse next(@AuthenticationPrincipal AuthPrincipal principal,
                                   @Parameter(description = "Mã buổi luyện (từ `MATCH_FOUND` hoặc `/api/match/current`).",
                                           example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID sessionId) {
        return matchService.next(principal.userId(), sessionId);
    }

    @Operation(summary = "Kết thúc buổi luyện", description = """
            **Khi nào gọi:** người dùng bấm kết thúc khi đang nói chuyện. Cũng gọi khi SDK Agora báo người kia đã rời phòng quá 15 đến 20 giây. Cần `Authorization: Bearer`.

            **Kết quả:** buổi sang `ENDED` (lý do `END`), người kia nhận `SESSION_ENDED`. Cuộc trò chuyện của hai người đã có từ lúc ghép (`session.conversationId`), vẫn còn sau buổi: dùng `conversationId` cho nút
            "Lưu bạn luyện" (`POST /api/conversations/{id}/friend-request`), nhắn tin (hai người chưa là bạn vẫn nhắn được), chặn. Phút luyện tự cộng cho cả hai nếu từ 30 giây trở lên.
            Buổi đã kết thúc rồi (hai máy cùng bấm) thì không làm gì, vẫn trả kết quả cuối. Gọi lặp lại vô hại.
            """)
    @ApiResponse(responseCode = "200", description = "Kết quả buổi: lý do, thời lượng (giây) và `conversationId` của hai người.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, hoặc bạn không thuộc về nó.")
    @PostMapping("/match/sessions/{sessionId}/end")
    public SessionSummaryResponse end(@AuthenticationPrincipal AuthPrincipal principal,
                                      @Parameter(description = "Mã buổi luyện.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID sessionId) {
        return matchService.end(principal.userId(), sessionId);
    }

    @Operation(summary = "Báo bật/tắt mic, camera", description = """
            **Khi nào gọi:** người dùng bật/tắt mic hoặc camera trong phòng gọi. Cần `Authorization: Bearer`. Gửi trường nào đổi trường đó (`mic`, `camera`), phải gửi ít nhất một.

            **Kết quả:** `204`. Người kia nhận sự kiện `PEER_MEDIA` ở `/user/queue/session` (`mic`, `camera` là trạng thái đầy đủ hiện tại của bạn) để hiện biểu tượng \"đối phương tắt mic\".
            Ai mở lại app giữa buổi thì đọc `peerMic`, `peerCamera` trong `GET /api/match/current` (`null` = người kia chưa báo lần nào). Hình và tiếng vẫn đi qua SDK Agora, API này chỉ lưu và báo trạng thái.
            """)
    @ApiResponse(responseCode = "204", description = "Đã ghi và đã báo cho người kia.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: không gửi `mic` lẫn `camera`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`SESSION_ENDED`: buổi đã kết thúc.")
    @PutMapping("/match/sessions/{sessionId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mediaStatus(@AuthenticationPrincipal AuthPrincipal principal,
                            @Parameter(description = "Mã buổi luyện.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID sessionId,
                            @RequestBody MediaStatusRequest request) {
        matchService.updateMedia(principal.userId(), sessionId, request.mic(), request.camera());
    }

    @Operation(summary = "Đánh giá buổi luyện (👍/👎)", description = """
            **Khi nào gọi:** người dùng bấm 👍 hoặc 👎 ở màn kết thúc buổi. Cần `Authorization: Bearer`. `rating` là `1` (👍) hoặc `-1` (👎).

            Chỉ đánh giá được **sau khi buổi kết thúc**. Đánh giá lại thì ghi đè đánh giá cũ của chính bạn; người kia không biết bạn đánh giá gì. Đánh giá chỉ dùng để thống kê chất lượng ghép cặp, không ảnh hưởng điểm hay trình độ của ai.
            """)
    @ApiResponse(responseCode = "204", description = "Đã ghi đánh giá.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `rating` không phải `1` hoặc `-1`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`SESSION_NOT_ENDED`: buổi còn đang diễn ra.")
    @PostMapping("/match/sessions/{sessionId}/rating")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rate(@AuthenticationPrincipal AuthPrincipal principal,
                     @Parameter(description = "Mã buổi luyện.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID sessionId,
                     @RequestBody RatingRequest request) {
        matchService.rate(principal.userId(), sessionId, request.rating());
    }

    @Operation(summary = "Xem bộ lọc ghép cặp", description = """
            **Khi nào gọi:** mở màn Luyện với người để hiện bộ lọc đang lưu (trình độ chấp nhận, chủ đề). Cần `Authorization: Bearer`.
            Mặc định: chỉ người cùng bậc, chủ đề nào cũng được. Bậc: A (A1, A2), B (B1, B2), C (C1, C2).
            """)
    @ApiResponse(responseCode = "200", description = "Bộ lọc hiện tại.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping("/match/preferences")
    public MatchPreferencesResponse preferences(@AuthenticationPrincipal AuthPrincipal principal) {
        return preferenceService.get(principal.userId());
    }

    @Operation(summary = "Sửa bộ lọc ghép cặp", description = """
            **Khi nào gọi:** người dùng đổi bộ lọc ở màn Luyện với người. Cần `Authorization: Bearer`. Gửi trường nào đổi trường đó, trường không gửi giữ nguyên.

            Ít nhất một trong ba cờ trình độ phải bật; tối đa 5 chủ đề, đều phải có trong `GET /api/topics`; mảng `topics` rỗng nghĩa là chủ đề nào cũng được.
            Bộ lọc mới áp dụng từ lần bấm tìm kế tiếp (người đang chờ giữ bộ lọc lúc bấm).
            """)
    @ApiResponse(responseCode = "200", description = "Bộ lọc sau khi sửa.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: tắt hết cả ba cờ trình độ, chủ đề không có trong danh sách, hoặc quá 5 chủ đề.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PutMapping("/match/preferences")
    public MatchPreferencesResponse updatePreferences(@AuthenticationPrincipal AuthPrincipal principal, @RequestBody MatchPreferencesRequest request) {
        return preferenceService.update(principal.userId(), request);
    }

    @Operation(summary = "Danh sách chủ đề", description = """
            **Khi nào gọi:** hiện các chip chọn chủ đề ở màn Luyện với người. Cần `Authorization: Bearer`.
            `code` là mã dùng khi lưu bộ lọc; `name` là tên tiếng Việt để hiển thị.

            **Danh sách do admin quản lý** (thêm, sửa, ẩn, đổi thứ tự trên web admin) nên app **không được giữ danh sách cứng**: gọi API này mỗi lần mở màn Luyện với người
            và vẽ các nút theo đúng thứ tự trả về. Chủ đề bị ẩn không có trong danh sách và không chọn thêm được (`400 VALIDATION_ERROR` khi lưu bộ lọc).
            Tên chủ đề của một buổi luyện (`session.topic` chỉ là mã) tra từ danh sách này; mã không còn trong danh sách (chủ đề đã ẩn) thì không hiện tên.
            """)
    @ApiResponse(responseCode = "200", description = "Các chủ đề đang hiện, theo thứ tự hiển thị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping("/topics")
    public List<TopicResponse> topics() {
        return topicService.listActive().stream().map(t -> new TopicResponse(t.code(), t.name())).toList();
    }
}
