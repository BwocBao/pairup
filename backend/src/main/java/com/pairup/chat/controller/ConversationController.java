package com.pairup.chat.controller;

import com.pairup.chat.dto.ConversationResponse;
import com.pairup.chat.dto.EditMessageRequest;
import com.pairup.chat.dto.MarkReadRequest;
import com.pairup.chat.dto.MarkReadResponse;
import com.pairup.chat.dto.MessagePage;
import com.pairup.chat.dto.MessageResponse;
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
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * API tin nhắn riêng (phần REST). Gửi tin và nhận tin theo thời gian thực đi qua WebSocket (xem DmWebSocketController và
 * docs/websocket.md); các API ở đây dùng để mở màn Tin nhắn, tải lịch sử, LẤY BÙ tin đã lỡ khi mất kết nối, báo đã đọc, chặn.
 *
 * Đường dẫn                                         Mô tả
 * GET  /api/conversations                            danh sách cuộc trò chuyện (màn Tin nhắn)
 * GET  /api/conversations/{id}/messages              lịch sử, hoặc lấy bù tin sau một mốc
 * POST /api/conversations/{id}/read                  báo đã đọc
 * POST /api/conversations/{id}/images                gửi ảnh (multipart)
 * PUT  /api/conversations/{id}/messages/{messageId}  sửa tin chữ của mình
 * DELETE /api/conversations/{id}/messages/{messageId} thu hồi tin của mình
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

    @Operation(summary = "Gửi ảnh", description = """
            **Khi nào gọi:** người dùng chọn một ảnh để gửi trong khung chat. Cần `Authorization: Bearer`. Ảnh đi bằng REST (không đi qua WebSocket vì quá lớn).

            **Gửi:** `multipart/form-data` với **một phần tên đúng là `file`** chứa ảnh (chỉ **JPEG hoặc PNG**, tối đa **2 MB**, mỗi cạnh từ 64 đến 4096 điểm ảnh) và tham số
            **`clientMsgId`** trên đường dẫn (mã do app tự đặt cho mỗi ảnh, cùng dạng và cùng ý nghĩa chống trùng như khi gửi tin chữ). Nên nén bằng `Bitmap.compress(JPEG, 80, ...)` trước khi gửi.

            **Server tự xử lý:** kiểm tra đây thật sự là ảnh (không tin đuôi tên file), thu nhỏ cho cạnh dài tối đa 1600 điểm ảnh (giữ nguyên tỉ lệ, không cắt), xóa EXIF, lưu lên Cloudinary.

            **Nhận:** `200` kèm tin vừa gửi (`type = IMAGE`, `imageUrl`, `content` rỗng). Người kia nhận sự kiện `MESSAGE` ở `/user/queue/dm` (hoặc thông báo đẩy "Đã gửi một ảnh" nếu không mở app);
            mọi máy của bạn nhận `ACK` như khi gửi tin chữ. **Gửi lặp lại cùng `clientMsgId`** (mạng chập chờn, bấm lại) trả lại đúng tin đã có, không tải ảnh lên lần nữa, không báo lại người kia.

            **Giới hạn:** tối đa 10 ảnh mỗi 10 phút cho mỗi người. Không gửi được khi đang chặn nhau (`403 BLOCKED`).
            """)
    @ApiResponse(responseCode = "200", description = "Đã gửi (hoặc là gửi lặp lại và đây là tin đã có). Tin có `type = IMAGE` và `imageUrl`.")
    @ApiResponse(responseCode = "400", description = "`INVALID_IMAGE`: không phải ảnh JPEG/PNG hợp lệ, ảnh hỏng, quá nhỏ hoặc quá lớn về kích thước, hoặc thiếu phần `file`. `VALIDATION_ERROR`: `clientMsgId` sai dạng.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`BLOCKED`: một trong hai đang chặn người kia.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện này (hoặc bạn không thuộc về nó).")
    @ApiResponse(responseCode = "409", description = "`CLIENT_MSG_ID_REUSED`: `clientMsgId` này đã được dùng cho một tin ở cuộc trò chuyện khác.")
    @ApiResponse(responseCode = "413", description = "`PAYLOAD_TOO_LARGE`: tệp quá 2 MB.")
    @ApiResponse(responseCode = "415", description = "Không gửi dạng `multipart/form-data`.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: gửi quá 10 ảnh trong 10 phút.")
    @ApiResponse(responseCode = "502", description = "`IMAGE_UPLOAD_FAILED`: dịch vụ lưu ảnh lỗi, chưa gửi gì, cho người dùng thử lại.")
    @ApiResponse(responseCode = "503", description = "`STORAGE_UNAVAILABLE`: máy chủ chưa bật chức năng tải ảnh.")
    @PostMapping(path = "/{conversationId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MessageResponse sendImage(@AuthenticationPrincipal AuthPrincipal principal,
                                     @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId,
                                     @Parameter(description = "Mã do app đặt cho ảnh này (1 đến 40 ký tự: chữ, số, gạch ngang, gạch dưới), chống gửi trùng.", example = "5f8e2c1a-7b3d")
                                     @RequestParam String clientMsgId,
                                     @RequestPart("file") MultipartFile file) {
        return messageService.sendImage(principal.userId(), conversationId, clientMsgId, file);
    }

    @Operation(summary = "Sửa tin chữ của mình", description = """
            **Khi nào gọi:** người dùng sửa một tin chữ mình đã gửi. Cần `Authorization: Bearer`.

            **Quy tắc:** chỉ sửa được **tin chữ của chính mình**, **trong 15 phút** kể từ lúc gửi, khi tin **chưa thu hồi** và hai người **không đang chặn nhau**. Nội dung mới 1 đến 1000 ký tự.
            Nội dung giống hệt bản hiện tại thì không làm gì (không đánh dấu đã chỉnh sửa).

            **Nhận:** `200` kèm tin sau khi sửa (`editedAt` có giá trị: hiện nhãn "đã chỉnh sửa"). Cả hai người (mọi thiết bị, kể cả máy khác của bạn) nhận sự kiện `MESSAGE_EDITED` ở `/user/queue/dm`
            kèm tin mới; app thay tin cùng `id`. Thông báo đẩy đã hiện ở máy người kia trước đó không được cập nhật. Server chỉ giữ bản gốc ở lần sửa đầu tiên cho admin xem khi có báo cáo; người dùng chỉ thấy bản mới nhất.

            **Giới hạn:** cùng mức tần suất với gửi tin (20 lần mỗi 10 giây).
            """)
    @ApiResponse(responseCode = "200", description = "Đã sửa (hoặc nội dung không đổi). Trả tin hiện tại.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: nội dung rỗng, quá 1000 ký tự hoặc chứa ký tự không hợp lệ.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`NOT_SENDER`: tin của người kia. `BLOCKED`: đang chặn nhau.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện hoặc tin này (hoặc bạn không thuộc cuộc trò chuyện).")
    @ApiResponse(responseCode = "409", description = "`MESSAGE_DELETED`: tin đã thu hồi. `NOT_EDITABLE`: tin ảnh. `EDIT_WINDOW_PASSED`: quá 15 phút kể từ lúc gửi.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: sửa quá nhanh.")
    @PutMapping("/{conversationId}/messages/{messageId}")
    public MessageResponse editMessage(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId,
                                       @Parameter(description = "Mã tin cần sửa.", example = "105") @PathVariable Long messageId,
                                       @RequestBody EditMessageRequest request) {
        return messageService.edit(principal.userId(), conversationId, messageId, request == null ? null : request.content());
    }

    @Operation(summary = "Thu hồi tin của mình (xóa với cả hai bên)", description = """
            **Khi nào gọi:** người dùng chọn "Thu hồi" ở một tin (chữ hay ảnh) mình đã gửi. Cần `Authorization: Bearer`.

            **Quy tắc:** chỉ thu hồi được **tin của chính mình**, **bất kỳ lúc nào**, kể cả khi đang chặn nhau. Gọi lặp lại vô hại (trả lại tin đã thu hồi, không báo lại).

            **Nhận:** `200` kèm tin đã thu hồi (`deleted = true`, không còn `content` hay `imageUrl`, vẫn giữ `id`, `senderId`, `createdAt`). Cả hai người (mọi thiết bị) nhận sự kiện `MESSAGE_DELETED`
            ở `/user/queue/dm`; app **giữ chỗ tin đó trong cuộc trò chuyện** và hiện "Tin nhắn đã được thu hồi". Tin đã thu hồi không tính vào số tin chưa đọc. Lịch sử và danh sách cuộc trò chuyện
            cũng trả tin ở dạng đã thu hồi.

            **Xóa thật hay chỉ ẩn:** ảnh và nội dung bị **xóa thật** trên server, trừ khi người kia đã từng báo cáo bạn: khi đó tin chỉ bị ẩn khỏi người dùng còn nội dung vẫn được giữ cho admin xem làm bằng chứng.
            Thông báo đẩy đã hiện ở máy người kia trước đó không bị gỡ.
            """)
    @ApiResponse(responseCode = "200", description = "Đã thu hồi (hoặc đã thu hồi từ trước). Trả tin ở dạng đã thu hồi.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`NOT_SENDER`: tin của người kia.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có cuộc trò chuyện hoặc tin này (hoặc bạn không thuộc cuộc trò chuyện).")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: thao tác quá nhanh.")
    @ApiResponse(responseCode = "502", description = "`MESSAGE_DELETE_FAILED`: không xóa được ảnh trên dịch vụ lưu ảnh, tin giữ nguyên, cho người dùng thử lại.")
    @DeleteMapping("/{conversationId}/messages/{messageId}")
    public MessageResponse deleteMessage(@AuthenticationPrincipal AuthPrincipal principal,
                                         @Parameter(description = "Mã cuộc trò chuyện.") @PathVariable Long conversationId,
                                         @Parameter(description = "Mã tin cần thu hồi.", example = "105") @PathVariable Long messageId) {
        return messageService.delete(principal.userId(), conversationId, messageId);
    }
}
