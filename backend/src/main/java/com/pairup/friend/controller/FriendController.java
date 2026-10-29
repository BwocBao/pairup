package com.pairup.friend.controller;

import com.pairup.chat.dto.ConversationResponse;
import com.pairup.chat.service.ConversationService;
import com.pairup.common.security.AuthPrincipal;
import com.pairup.friend.service.FriendService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API kết bạn trong một cuộc trò chuyện. Không có tìm kiếm người dùng: kết bạn với người đã có cuộc trò chuyện chung (nút "Kết bạn" trong màn chat;
 * sau này thêm nút "Lưu bạn luyện" sau buổi ghép ngẫu nhiên, dùng lại đúng FriendService). Sự kiện báo cho người kia (popup lời mời, "Hai bạn đã là bạn",
 * bị từ chối) đi qua WebSocket /user/queue/friend (xem docs/websocket.md mục 11), không phải các API này.
 *
 * Đường dẫn                                                             Mô tả
 * POST   /api/conversations/{id}/friend-request                          gửi lời mời (hoặc thành bạn ngay nếu người kia đã mời mình)
 * POST   /api/conversations/{id}/friend-request/accept                   chấp nhận lời mời của người kia
 * POST   /api/conversations/{id}/friend-request/decline                  từ chối lời mời của người kia
 * DELETE /api/conversations/{id}/friend                                  hủy bạn
 *
 * Mọi API cần đăng nhập; người dùng luôn lấy từ token và phải thuộc cuộc trò chuyện (không thì 404). Mỗi API trả LẠI tóm tắt cuộc trò chuyện
 * (cùng dạng một dòng của danh sách) để app cập nhật nút ngay, không phải tải lại danh sách.
 */
@Tag(name = "8. Tin nhắn")
@RestController
@RequestMapping("/api/conversations/{conversationId}")
public class FriendController {

    private final FriendService friendService;
    private final ConversationService conversationService;

    public FriendController(FriendService friendService, ConversationService conversationService) {
        this.friendService = friendService;
        this.conversationService = conversationService;
    }

    @Operation(summary = "Gửi lời mời kết bạn (nút Kết bạn trong màn chat)", description = """
            **Khi nào gọi:** người dùng bấm "Kết bạn" trong màn chat với người **chưa là bạn** (`friendStatus` = `NONE`). Cần `Authorization: Bearer`.

            **Kết quả theo trạng thái hiện tại:**
            - `NONE` → thành `REQUEST_SENT`: người kia nhận popup (nếu đang mở app) qua WebSocket `FRIEND_REQUEST` và thấy mục trong màn Thông báo. **Bên nhận luôn được hỏi lại, không tự thành bạn.**
            - `REQUEST_RECEIVED` (người kia đã mời mình trước) → thành bạn **ngay** (`FRIENDS`), cả hai nhận `FRIEND_ACCEPTED`.
            - `REQUEST_SENT` hoặc `FRIENDS` → không làm gì, trả lại trạng thái hiện tại (bấm lặp lại vô hại, không tạo thêm lời mời).

            Không giới hạn số lần gửi và không có thời gian chờ sau khi bị từ chối. Hai người bấm gần như cùng lúc vẫn ra đúng một lời mời rồi thành bạn.

            **Nhận:** tóm tắt cuộc trò chuyện (cùng dạng một dòng của `GET /api/conversations`) với `friendStatus` mới, để đổi nút ngay.
            """)
    @ApiResponse(responseCode = "200", description = "Đã xử lý. Xem `friendStatus` trong kết quả: `REQUEST_SENT` (đã gửi lời mời) hoặc `FRIENDS` (thành bạn ngay).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`BLOCKED`: một trong hai người đang chặn người kia, không gửi lời mời được.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này, hoặc bạn không thuộc về nó.")
    @PostMapping("/friend-request")
    public ConversationResponse sendRequest(@AuthenticationPrincipal AuthPrincipal principal,
                                            @Parameter(description = "Mã cuộc trò chuyện.", example = "12") @PathVariable Long conversationId) {
        return conversationService.summary(principal.userId(), friendService.sendRequest(principal.userId(), conversationId));
    }

    @Operation(summary = "Chấp nhận lời mời kết bạn", description = """
            **Khi nào gọi:** người dùng bấm "Chấp nhận" ở popup lời mời, trong màn Thông báo hoặc trong màn chat (khi `friendStatus` = `REQUEST_RECEIVED`).
            Cần `Authorization: Bearer`.

            **Kết quả:** hai người thành bạn (`FRIENDS`). Cả hai nhận sự kiện WebSocket `FRIEND_ACCEPTED` ("Hai bạn đã là bạn"), mục lời mời trong màn Thông báo
            mất nút Chấp nhận / Từ chối. Nếu đã là bạn rồi (ví dụ hai thiết bị cùng bấm) thì không làm gì và vẫn trả `200`.

            **Nhận:** tóm tắt cuộc trò chuyện với `friendStatus` mới.
            """)
    @ApiResponse(responseCode = "200", description = "Hai người đã là bạn (`friendStatus` = `FRIENDS`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`BLOCKED`: đang chặn nhau nên không thành bạn được. Bỏ chặn trước.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`NO_PENDING_REQUEST`: không có lời mời nào của người kia đang chờ bạn (đã bị từ chối, hoặc lời mời là của chính bạn). Tải lại trạng thái.")
    @PostMapping("/friend-request/accept")
    public ConversationResponse accept(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Parameter(description = "Mã cuộc trò chuyện.", example = "12") @PathVariable Long conversationId) {
        return conversationService.summary(principal.userId(), friendService.accept(principal.userId(), conversationId));
    }

    @Operation(summary = "Từ chối lời mời kết bạn", description = """
            **Khi nào gọi:** người dùng bấm "Từ chối" ở popup lời mời, trong màn Thông báo hoặc trong màn chat (khi `friendStatus` = `REQUEST_RECEIVED`).
            Cần `Authorization: Bearer`.

            **Kết quả:** về `NONE`. Người đã mời nhận sự kiện WebSocket `FRIEND_DECLINED` ("A đã từ chối kết bạn"); mục lời mời của bạn mất nút. Người đã mời có thể gửi
            lại ngay (không có thời gian chờ). Vẫn từ chối được khi đang chặn nhau.

            **Nhận:** tóm tắt cuộc trò chuyện với `friendStatus` mới.
            """)
    @ApiResponse(responseCode = "200", description = "Đã từ chối (`friendStatus` = `NONE`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`NO_PENDING_REQUEST`: không có lời mời nào của người kia đang chờ bạn (đã thành bạn, hoặc lời mời là của chính bạn). Tải lại trạng thái.")
    @PostMapping("/friend-request/decline")
    public ConversationResponse decline(@AuthenticationPrincipal AuthPrincipal principal,
                                        @Parameter(description = "Mã cuộc trò chuyện.", example = "12") @PathVariable Long conversationId) {
        return conversationService.summary(principal.userId(), friendService.decline(principal.userId(), conversationId));
    }

    @Operation(summary = "Hủy bạn", description = """
            **Khi nào gọi:** người dùng xác nhận "Hủy bạn" (menu của cuộc trò chuyện). Cần `Authorization: Bearer`.

            **Kết quả:** về `NONE`. **Cuộc trò chuyện và tin nhắn vẫn còn**, vẫn nhắn tin được; chỉ không gọi được cho tới khi kết bạn lại. Người kia **không** nhận sự kiện riêng,
            họ thấy trạng thái mới ở lần tải danh sách cuộc trò chuyện kế tiếp (nút gọi sẽ bị từ chối nếu họ vẫn bấm trước đó). Nếu hai người chưa là bạn thì không làm gì
            (gọi lặp lại vô hại) và không đụng tới lời mời đang chờ.

            **Nhận:** tóm tắt cuộc trò chuyện với `friendStatus` mới.
            """)
    @ApiResponse(responseCode = "200", description = "Hai người không còn là bạn (`friendStatus` = `NONE`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này, hoặc bạn không thuộc về nó.")
    @DeleteMapping("/friend")
    public ConversationResponse unfriend(@AuthenticationPrincipal AuthPrincipal principal,
                                         @Parameter(description = "Mã cuộc trò chuyện.", example = "12") @PathVariable Long conversationId) {
        return conversationService.summary(principal.userId(), friendService.unfriend(principal.userId(), conversationId));
    }
}
