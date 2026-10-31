package com.pairup.chat.controller;

import com.pairup.chat.dto.ConversationResponse;
import com.pairup.chat.dto.MarkReadRequest;
import com.pairup.chat.dto.MarkReadResponse;
import com.pairup.chat.dto.MessagePage;
import com.pairup.chat.dto.OpenConversationRequest;
import com.pairup.chat.service.ConversationService;
import com.pairup.chat.service.MessageService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API tin nhắn riêng (phần REST). Gửi tin và nhận tin theo thời gian thực đi qua WebSocket (xem DmWebSocketController và
 * docs/websocket.md); các API ở đây dùng để mở màn Tin nhắn, tải lịch sử, LẤY BÙ tin đã lỡ khi mất kết nối, báo đã đọc, chặn.
 *
 * Đường dẫn                                         Mô tả
 * POST /api/conversations                            mở cuộc trò chuyện với một người (ĐƯỜNG TẠM, mặc định tắt)
 * GET  /api/conversations                            danh sách cuộc trò chuyện (màn Tin nhắn)
 * GET  /api/conversations/{id}/messages              lịch sử, hoặc lấy bù tin sau một mốc
 * POST /api/conversations/{id}/read                  báo đã đọc
 * POST /api/conversations/{id}/block, unblock        chặn, bỏ chặn
 *
 * Mọi API cần đăng nhập. Người dùng luôn lấy từ token (AuthPrincipal), và mọi API có {id} đều kiểm tra mình thuộc cuộc trò chuyện đó.
 */
@Tag(name = "8. Tin nhắn",
        description = "Cuộc trò chuyện và tin nhắn riêng giữa hai người. Gửi và nhận tin theo thời gian thực qua WebSocket "
                + "(/app/dm/send và /user/queue/dm, xem docs/websocket.md); các API này dùng cho danh sách, lịch sử, lấy bù tin đã lỡ, đã đọc và chặn.")
@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationService conversationService;
    private final MessageService messageService;

    public ConversationController(ConversationService conversationService, MessageService messageService) {
        this.conversationService = conversationService;
        this.messageService = messageService;
    }

    /**
     * MỞ CUỘC TRÒ CHUYỆN. Luồng: kiểm tra chức năng đang bật, kiểm tra người kia hợp lệ, tạo kiểu "thêm nếu chưa có"
     * (hai người cùng mở một lúc vẫn ra một cuộc trò chuyện), trả tóm tắt. 201 nếu vừa tạo, 200 nếu đã có.
     */
    @Operation(summary = "Mở cuộc trò chuyện với một người (đường tạm cho giai đoạn phát triển)", description = """
            **Đây là API TẠM.** Theo thiết kế thật, cuộc trò chuyện chỉ xuất hiện sau khi hai người được ghép cặp luyện chung (chức năng ghép cặp chưa làm).
            Trong lúc chờ, API này cho phép tạo cuộc trò chuyện để thử nhắn tin. Máy chủ **tắt mặc định**; muốn dùng, đặt `CHAT_DEV_CREATE=true`
            trong `.env` rồi chạy lại. Khi tắt, API trả `403 FEATURE_DISABLED`. Sẽ bị bỏ khi có ghép cặp.

            **Gửi:** `userId` của người muốn nhắn. Cần `Authorization: Bearer`.

            **Nhận:** tóm tắt cuộc trò chuyện (cùng dạng một dòng của danh sách). Mỗi cặp hai người chỉ có **một** cuộc trò chuyện:
            mở lại hoặc người kia mở sẽ trả đúng cuộc trò chuyện cũ (`200`), tạo mới trả `201`.

            **Lưu ý:** người chưa là bạn vẫn nhắn được, chỉ không gọi được.
            """)
    @ApiResponse(responseCode = "201", description = "Vừa tạo cuộc trò chuyện mới.")
    @ApiResponse(responseCode = "200", description = "Cuộc trò chuyện đã có từ trước, trả lại cái cũ.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: thiếu hoặc sai `userId`, hoặc tự nhắn cho chính mình.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`FEATURE_DISABLED`: máy chủ chưa bật API tạm này.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có người dùng này (hoặc chưa xác nhận email, hoặc bị khóa).")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: mở quá 30 cuộc trò chuyện mỗi giờ.")
    @PostMapping
    public ResponseEntity<ConversationResponse> open(@AuthenticationPrincipal AuthPrincipal principal,
                                                     @Valid @RequestBody OpenConversationRequest request) {
        ConversationService.Opened opened = conversationService.open(principal.userId(), request.userId());
        ConversationResponse body = conversationService.summary(principal.userId(), opened.conversation());
        return ResponseEntity.status(opened.created() ? HttpStatus.CREATED : HttpStatus.OK).body(body);
    }

    /** DANH SÁCH CUỘC TRÒ CHUYỆN của người đang đăng nhập. Luồng: lấy tối đa 100 cuộc mới hoạt động nhất, dựng bằng 5 truy vấn cố định. */
    @Operation(summary = "Danh sách cuộc trò chuyện (màn Tin nhắn)", description = """
            **Khi nào gọi:** khi mở màn Tin nhắn, và khi nối lại WebSocket (để cập nhật số tin chưa đọc). Cần `Authorization: Bearer`.

            **Nhận:** mảng các cuộc trò chuyện, **cái có hoạt động mới nhất ở đầu**, tối đa 100. Mỗi dòng gồm:
            - `id`: mã cuộc trò chuyện, dùng cho các API bên dưới và khi gửi tin qua WebSocket.
            - `peer`: người kia (tên, ảnh đại diện).
            - `lastMessage`: tin cuối (`null` nếu chưa có tin nào) để hiện xem trước.
            - `unreadCount`: số tin chưa đọc của người kia gửi, hiện chấm đỏ khi lớn hơn 0.
            - `friendStatus`: `NONE` (hiện nút **Kết bạn**), `REQUEST_SENT` (hiện **Đã gửi lời mời**), `REQUEST_RECEIVED` (hiện **Chấp nhận / Từ chối**),
              `FRIENDS`. Dùng bật hoặc làm mờ **nút gọi** ở góc phải màn chat (chỉ `FRIENDS` mới gọi được). Các API kết bạn nằm cùng nhóm này
              (`/friend-request`, `/accept`, `/decline`, `DELETE /friend`); sự kiện báo cho người kia đi qua WebSocket `/user/queue/friend`.
            - `blockStatus`: `NONE`, `BLOCKED_BY_ME` (hiện nút Bỏ chặn), `BLOCKED_ME` (hiện không thể trả lời cuộc trò chuyện này).

            **Cuộc trò chuyện với người lạ vừa ghép cặp bị ẨN** cho tới khi có tin đầu tiên, hoặc hai người thành bạn (đã mời hoặc đã là bạn), hoặc đang trong một buổi ghép:
            bấm Next liên tục không để lại danh sách đầy cuộc trò chuyện rỗng. Cuộc trò chuyện đó vẫn tồn tại và nhắn được (mã lấy từ `conversationId` của buổi).

            **Mẹo:** nếu nhận tin mới qua WebSocket ở một cuộc trò chuyện chưa có trong danh sách (người lạ nhắn đến), gọi lại API này.
            """)
    @ApiResponse(responseCode = "200", description = "Danh sách cuộc trò chuyện, mới hoạt động nhất ở đầu.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public List<ConversationResponse> list(@AuthenticationPrincipal AuthPrincipal principal) {
        return conversationService.list(principal.userId());
    }

    /** LỊCH SỬ TIN NHẮN. Luồng: kiểm tra mình thuộc cuộc trò chuyện (không thì 404), chọn truy vấn theo before/after, trả một trang. */
    @Operation(summary = "Lịch sử tin nhắn, và lấy bù tin đã lỡ", description = """
            **Cần** `Authorization: Bearer`, và bạn phải thuộc cuộc trò chuyện (nếu không trả `404`, không tiết lộ cuộc trò chuyện có tồn tại).

            **Ba cách dùng** (`before` và `after` không dùng cùng lúc):
            1. **Mở màn chat:** không truyền gì. Trả trang tin **mới nhất**, **mới nhất trước**.
            2. **Cuộn lên xem thêm:** `before=<mã tin cũ nhất đang có>`. Trả các tin cũ hơn, mới nhất trước.
            3. **Lấy bù sau khi mất kết nối:** `after=<mã tin lớn nhất đang có>`. Trả các tin **mới hơn**, **cũ nhất trước**
               (ghép nối đuôi vào danh sách đang có). Đây là cách lấy lại tin gửi lúc app bị rớt mạng, vì WebSocket không đảm bảo giao tin.

            `limit` từ 1 đến 100, mặc định 30. `hasMore = true` nghĩa là còn tin nữa, gọi tiếp với mã tin cuối của trang vừa nhận.

            **Quy trình nối lại WebSocket:** nối lại, đăng ký lại kênh, rồi với từng cuộc trò chuyện đang mở gọi `after=<mã tin lớn nhất>`.
            Nếu app chưa có tin nào của cuộc trò chuyện đó thì gọi không tham số.
            """)
    @ApiResponse(responseCode = "200", description = "Một trang tin nhắn. Thứ tự tùy cách dùng (xem phần mô tả).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` ngoài 1 đến 100, hoặc truyền cả `before` lẫn `after`, hoặc mã cuộc trò chuyện sai kiểu.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này (hoặc bạn không thuộc về nó).")
    @GetMapping("/{conversationId}/messages")
    public MessagePage messages(@AuthenticationPrincipal AuthPrincipal principal,
                                @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId,
                                @Parameter(description = "Chỉ lấy các tin CŨ HƠN tin có mã này (cuộn lên xem thêm). Không dùng chung với after.")
                                @RequestParam(required = false) Long before,
                                @Parameter(description = "Chỉ lấy các tin MỚI HƠN tin có mã này (lấy bù), cũ nhất trước. Không dùng chung với before.")
                                @RequestParam(required = false) Long after,
                                @Parameter(description = "Số tin tối đa mỗi trang, từ 1 đến 100. Mặc định 30.")
                                @RequestParam(required = false) Integer limit) {
        return messageService.history(principal.userId(), conversationId, before, after, limit);
    }

    /** BÁO ĐÃ ĐỌC. Luồng: kiểm tra thành viên, đánh dấu các tin của người kia tới mã đó, báo cho người kia qua WebSocket (sự kiện READ). */
    @Operation(summary = "Báo đã đọc", description = """
            **Khi nào gọi:** khi người dùng đã xem tin (mở màn chat, hoặc cuộn tới tin mới nhất). Cần `Authorization: Bearer`.

            **Gửi:** `upToMessageId` là mã tin mới nhất người dùng đã thấy. Mọi tin **của người kia** có mã không lớn hơn mã này
            được đánh dấu đã đọc (tin của chính mình không bị ảnh hưởng).

            **Nhận:** `readCount` là số tin vừa được đánh dấu. Gọi lặp lại trả `0` và vô hại.

            **Hiệu ứng:** người kia (nếu đang kết nối) nhận sự kiện `READ` qua `/user/queue/dm` để hiện dấu đã xem ở tin họ gửi.
            Số `unreadCount` trong danh sách cuộc trò chuyện giảm tương ứng.
            """)
    @ApiResponse(responseCode = "200", description = "Số tin vừa đánh dấu đã đọc.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: thiếu hoặc sai `upToMessageId`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này (hoặc bạn không thuộc về nó).")
    @PostMapping("/{conversationId}/read")
    public MarkReadResponse markRead(@AuthenticationPrincipal AuthPrincipal principal,
                                     @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId,
                                     @Valid @RequestBody MarkReadRequest request) {
        return new MarkReadResponse(messageService.markRead(principal.userId(), conversationId, request.upToMessageId()));
    }

    @Operation(summary = "Chặn người kia", description = """
            **Khi nào gọi:** nút Chặn trong màn chat. Cần `Authorization: Bearer`, không cần gửi nội dung.

            **Hiệu ứng:** từ giờ **cả hai chiều không nhắn được cho nhau** (gửi tin báo lỗi `BLOCKED`), và sau này cũng không gọi được.
            **Không xóa tin cũ, không đổi quan hệ bạn bè.** Người bị chặn không được thông báo; họ thấy `blockStatus = BLOCKED_ME` trong danh sách
            và lỗi `BLOCKED` khi gửi. Gọi lặp lại vô hại.

            **App làm tiếp:** thay ô nhập tin nhắn bằng dòng Đã chặn kèm nút Bỏ chặn.
            """)
    @ApiResponse(responseCode = "204", description = "Đã chặn (hoặc vốn đã chặn).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này (hoặc bạn không thuộc về nó).")
    @PostMapping("/{conversationId}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@AuthenticationPrincipal AuthPrincipal principal,
                      @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId) {
        conversationService.block(principal.userId(), conversationId);
    }

    @Operation(summary = "Bỏ chặn người kia", description = """
            **Khi nào gọi:** nút Bỏ chặn (chỉ người đã chặn mới thấy). Cần `Authorization: Bearer`, không cần gửi nội dung.

            **Hiệu ứng:** bỏ phần **mình** chặn; nếu người kia cũng đang chặn mình thì vẫn chưa nhắn được. Cuộc trò chuyện và tin cũ còn nguyên.
            Gọi khi chưa chặn cũng trả `204`.
            """)
    @ApiResponse(responseCode = "204", description = "Đã bỏ chặn (hoặc vốn chưa chặn).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này (hoặc bạn không thuộc về nó).")
    @PostMapping("/{conversationId}/unblock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@AuthenticationPrincipal AuthPrincipal principal,
                        @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId) {
        conversationService.unblock(principal.userId(), conversationId);
    }
}
