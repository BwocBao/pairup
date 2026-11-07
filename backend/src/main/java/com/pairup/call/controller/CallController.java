package com.pairup.call.controller;

import com.pairup.call.dto.CallResponse;
import com.pairup.call.service.CallService;
import com.pairup.call.service.CallService.Started;
import com.pairup.common.security.AuthPrincipal;
import com.pairup.match.dto.MediaStatusRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * API gọi video cho bạn bè ("Mời luyện lại"). Hình và tiếng đi thẳng giữa hai máy qua SDK Agora; các API này chỉ lo LỜI MỜI (ai gọi ai, nhận,
 * từ chối, kết thúc) và ký token vào phòng. Sự kiện cho người kia (đổ chuông, đã nhận, bị hủy...) đi qua WebSocket /user/queue/call và thông báo đẩy FCM
 * (xem docs/websocket.md mục 12 và docs/android-guide.md mục cuộc gọi), không phải các API này.
 *
 * Đường dẫn                                          Mô tả
 * POST /api/conversations/{conversationId}/call       bấm gọi
 * POST /api/calls/{callId}/accept                     nhận
 * POST /api/calls/{callId}/reject                     từ chối
 * POST /api/calls/{callId}/end                        hủy lời mời (người gọi) / kết thúc cuộc gọi
 * PUT  /api/calls/{callId}/status                     báo bật/tắt mic, camera
 * GET  /api/calls/{callId}                            hỏi lại trạng thái, xin token mới
 *
 * Mọi API cần đăng nhập; người dùng luôn lấy từ token. Không phải người trong cuộc gọi thì 404 CALL_NOT_FOUND (không lộ cuộc gọi có tồn tại).
 */
@Tag(name = "8. Tin nhắn")
@RestController
@RequestMapping("/api")
public class CallController {

    private final CallService callService;

    public CallController(CallService callService) {
        this.callService = callService;
    }

    @Operation(summary = "Bấm gọi video cho bạn (Mời luyện lại)", description = """
            **Khi nào gọi:** người dùng bấm nút gọi / "Mời luyện lại" trong màn chat với một người **đã là bạn**. Cần `Authorization: Bearer`.

            **Kết quả theo tình huống** (xem `status` trong kết quả):
            - `RINGING` (`201`): cuộc gọi được tạo và đang đổ chuông, hết hạn lúc `expiresAt` (60 giây). Người kia nhận popup qua WebSocket `INVITE` (app mở) và thông báo đẩy FCM
              `CALL_INVITE` (app tắt hoặc ở nền). Bạn hiện màn "Đang mời..." toàn màn hình và chờ sự kiện `ACCEPTED`, `REJECTED`, `EXPIRED`.
            - `BUSY` (`201`): người kia đang ở cuộc gọi khác, **không đổ chuông**. Hiện "chưa thể nhận lúc này". Người kia có mục "cuộc gọi lỡ" trong Thông báo.
            - `RINGING` (`200`): bạn đã đang mời người này (bấm lặp lại), trả lại đúng cuộc đó, không tạo thêm.
            - `ACCEPTED` (`200`): người kia **vừa gọi bạn cùng lúc**, hệ thống tự nhận cuộc gọi của họ; kết quả có `agora` để vào phòng ngay.

            Cuộc gọi lỡ (người kia không nhận, hoặc bạn hủy) tự ghi vào Thông báo của họ. Phút nói chuyện tự cộng vào "Mục tiêu hôm nay" của cả hai khi kết thúc.
            """)
    @ApiResponse(responseCode = "200", description = "Trả lại cuộc đã có: bạn đang mời người này rồi (`RINGING`), hoặc người kia đang gọi bạn nên đã tự nhận (`ACCEPTED`, kèm `agora`).")
    @ApiResponse(responseCode = "201", description = "Đã tạo cuộc gọi: `RINGING` (đang đổ chuông) hoặc `BUSY` (người kia đang bận).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`NOT_FRIENDS`: chưa là bạn (hoặc đã hủy bạn). `BLOCKED`: một trong hai đang chặn người kia.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`ALREADY_IN_CALL`: bạn đang ở trong một cuộc gọi khác (đang đổ chuông hoặc đang nói chuyện), kết thúc nó trước.")
    @ApiResponse(responseCode = "503", description = "`CALL_NOT_CONFIGURED`: máy chủ chưa cấu hình dịch vụ gọi video (thiếu `AGORA_APP_ID`).")
    @PostMapping("/conversations/{conversationId}/call")
    public ResponseEntity<CallResponse> start(@AuthenticationPrincipal AuthPrincipal principal,
                                              @Parameter(description = "Mã cuộc trò chuyện với người muốn gọi.", example = "12") @PathVariable Long conversationId) {
        Started started = callService.start(principal.userId(), conversationId);
        return ResponseEntity.status(started.created() ? HttpStatus.CREATED : HttpStatus.OK).body(started.call());
    }

    @Operation(summary = "Nhận cuộc gọi", description = """
            **Khi nào gọi:** người được gọi bấm "Trả lời" (ở popup, bong bóng, hoặc màn cuộc gọi đến). Cần `Authorization: Bearer`.

            **Kết quả:** cuộc gọi sang `ACCEPTED`. Kết quả chứa `agora` (App ID, tên phòng, uid, token): đưa cho SDK Agora để **vào phòng ngay**.
            Người gọi nhận sự kiện WebSocket `ACCEPTED` kèm token của họ và cũng vào phòng. Nhận lặp lại (ví dụ bấm hai lần) vô hại, trả lại kết quả kèm token mới.

            Chỉ **người được gọi** mới nhận được. Nhận sau lúc hết hạn hoặc sau khi người gọi đã hủy thì bị từ chối.
            """)
    @ApiResponse(responseCode = "200", description = "Đã nhận (`status` = `ACCEPTED`), kèm `agora` để vào phòng.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`NOT_CALLEE`: bạn là người gọi, không phải người được gọi.")
    @ApiResponse(responseCode = "404", description = "`CALL_NOT_FOUND`: không có cuộc gọi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`CALL_EXPIRED`: đã quá 60 giây. `CALL_NOT_RINGING`: người gọi vừa hủy, hoặc cuộc gọi đã kết thúc. Tắt popup đi.")
    @PostMapping("/calls/{callId}/accept")
    public CallResponse accept(@AuthenticationPrincipal AuthPrincipal principal,
                               @Parameter(description = "Mã cuộc gọi (từ sự kiện `INVITE` hoặc thông báo đẩy `CALL_INVITE`).",
                                       example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID callId) {
        return callService.accept(principal.userId(), callId);
    }

    @Operation(summary = "Từ chối cuộc gọi", description = """
            **Khi nào gọi:** người được gọi bấm "Từ chối". Cần `Authorization: Bearer`.

            **Kết quả:** cuộc gọi sang `REJECTED`. Người gọi nhận sự kiện WebSocket `REJECTED` và hiện "chưa thể nhận lúc này". **Không** ghi cuộc gọi lỡ.
            Từ chối lặp lại vô hại. Chỉ **người được gọi** mới từ chối được (người gọi dùng `end` để hủy).
            """)
    @ApiResponse(responseCode = "200", description = "Đã từ chối (`status` = `REJECTED`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`NOT_CALLEE`: bạn là người gọi, không phải người được gọi.")
    @ApiResponse(responseCode = "404", description = "`CALL_NOT_FOUND`: không có cuộc gọi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`CALL_EXPIRED`: đã quá 60 giây. `CALL_NOT_RINGING`: cuộc gọi đã được nhận, hủy hoặc kết thúc.")
    @PostMapping("/calls/{callId}/reject")
    public CallResponse reject(@AuthenticationPrincipal AuthPrincipal principal,
                               @Parameter(description = "Mã cuộc gọi.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID callId) {
        return callService.reject(principal.userId(), callId);
    }

    @Operation(summary = "Hủy lời mời hoặc kết thúc cuộc gọi", description = """
            **Khi nào gọi:** người gọi bấm "Hủy lời mời" khi chưa ai nhận, hoặc **một trong hai người** bấm tắt máy khi đang gọi. Cần `Authorization: Bearer`.
            Cũng gọi khi SDK Agora báo người kia đã rời phòng quá 15 đến 20 giây (máy họ sập mà chưa bấm kết thúc).

            **Kết quả theo trạng thái:**
            - Chưa ai nhận (người gọi bấm): `CANCELLED`. Người kia mất popup và có mục "cuộc gọi lỡ".
            - Đang gọi: `ENDED`. Thời gian nói chuyện (từ lúc nhận) tự cộng vào "Mục tiêu hôm nay" của **cả hai** nếu từ 30 giây trở lên. Người kia nhận sự kiện `ENDED`.
            - Đã đóng rồi (hai máy cùng bấm, hoặc vừa hết hạn): không làm gì, vẫn trả `200` với trạng thái cuối. Gọi lặp lại vô hại.

            Người **được gọi** bấm khi còn đổ chuông thì bị từ chối: hãy dùng `reject`.
            """)
    @ApiResponse(responseCode = "200", description = "Cuộc gọi đã đóng (`CANCELLED`, `ENDED`, hoặc trạng thái cuối đã có). `durationSeconds` có khi đã kết thúc sau khi nhận.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`CALL_NOT_FOUND`: không có cuộc gọi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`NOT_CALLER`: bạn là người được gọi và cuộc gọi còn đổ chuông; dùng `reject` để từ chối.")
    @PostMapping("/calls/{callId}/end")
    public CallResponse end(@AuthenticationPrincipal AuthPrincipal principal,
                            @Parameter(description = "Mã cuộc gọi.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID callId) {
        return callService.end(principal.userId(), callId);
    }

    @Operation(summary = "Báo bật/tắt mic, camera trong cuộc gọi", description = """
            **Khi nào gọi:** người dùng bật/tắt mic hoặc camera khi đang gọi (cuộc gọi đã `ACCEPTED`). Cần `Authorization: Bearer`. Gửi trường nào đổi trường đó (`mic`, `camera`), phải gửi ít nhất một.

            **Kết quả:** `204`. Người kia nhận sự kiện `PEER_MEDIA` ở `/user/queue/call` (`mic`, `camera` là trạng thái đầy đủ hiện tại của bạn) để hiện biểu tượng "đối phương tắt mic"; bạn không nhận lại.
            Ai mở lại app giữa cuộc gọi thì đọc `peerMic`, `peerCamera` trong `GET /api/calls/{callId}` (`null` = người kia chưa báo lần nào). Hình và tiếng vẫn đi qua SDK Agora, API này chỉ lưu và báo trạng thái.
            Cuộc gọi chưa được nhận (còn đổ chuông) hoặc đã kết thúc thì không báo được (`409`).
            """)
    @ApiResponse(responseCode = "204", description = "Đã ghi và đã báo cho người kia.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: không gửi `mic` lẫn `camera`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`CALL_NOT_FOUND`: không có cuộc gọi này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`CALL_NOT_ACCEPTED`: cuộc gọi chưa được nhận hoặc đã kết thúc.")
    @PutMapping("/calls/{callId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mediaStatus(@AuthenticationPrincipal AuthPrincipal principal,
                            @Parameter(description = "Mã cuộc gọi.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID callId,
                            @RequestBody MediaStatusRequest request) {
        callService.updateMedia(principal.userId(), callId, request.mic(), request.camera());
    }

    @Operation(summary = "Hỏi lại trạng thái cuộc gọi / xin token mới", description = """
            **Khi nào gọi:**
            - App mở lên từ thông báo đẩy `CALL_INVITE` (hoặc vừa nối lại mạng): hỏi xem cuộc gọi **còn đổ chuông không** trước khi hiện màn cuộc gọi đến.
            - Người gọi **không nhận được** sự kiện `ACCEPTED` (mất WebSocket): hỏi để lấy `agora` và vào phòng.
            - Token sắp hết hạn (`agora.expiresAt`, khoảng 1 giờ): gọi lại để lấy token mới rồi đưa cho `RtcEngine.renewToken`.

            Cần `Authorization: Bearer`. **Kết quả:** trạng thái hiệu lực (cuộc đổ chuông đã quá hạn được báo `EXPIRED` ngay). Khi `status` = `ACCEPTED`, có `agora` với token
            mới ký cho bạn; các trạng thái khác `agora` là `null`.
            """)
    @ApiResponse(responseCode = "200", description = "Trạng thái hiện tại của cuộc gọi, kèm `agora` nếu đang `ACCEPTED`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`CALL_NOT_FOUND`: không có cuộc gọi này, hoặc bạn không thuộc về nó.")
    @GetMapping("/calls/{callId}")
    public CallResponse get(@AuthenticationPrincipal AuthPrincipal principal,
                            @Parameter(description = "Mã cuộc gọi.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b") @PathVariable UUID callId) {
        return callService.get(principal.userId(), callId);
    }
}
