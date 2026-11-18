package com.pairup.ai.controller;

import com.pairup.ai.dto.AiFeedbackResponse;
import com.pairup.ai.dto.AiSessionDetailResponse;
import com.pairup.ai.dto.AiSessionPageResponse;
import com.pairup.ai.dto.AiSessionResponse;
import com.pairup.ai.dto.ResumeSessionRequest;
import com.pairup.ai.dto.StartSessionRequest;
import com.pairup.ai.dto.StartedSessionResponse;
import com.pairup.ai.service.AiFeedbackService;
import com.pairup.ai.service.AiSessionService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Vòng đời buổi luyện với gia sư AI (Module 4) và bản nhận xét cuối buổi. Hội thoại thời gian thực (WebSocket) làm ở bước sau.
 *
 * Đường dẫn                              Mô tả
 * POST   /api/ai/sessions                bắt đầu buổi (409 đang có buổi chạy hoặc đang bận, 429 hết lượt hôm nay)
 * POST   /api/ai/sessions/{id}/resume   tiếp tục một buổi cũ (buổi mới nối tiếp, gia sư nhớ ngữ cảnh)
 * GET    /api/ai/sessions                lịch sử, mới nhất trước, phân trang bằng before
 * GET    /api/ai/sessions/{id}           xem lại hội thoại
 * POST   /api/ai/sessions/{id}/end       kết thúc buổi (xếp việc chấm điểm)
 * GET    /api/ai/sessions/{id}/feedback  bản nhận xét: điểm, lỗi, từ mới, gợi ý (PENDING cho tới khi chấm xong)
 * DELETE /api/ai/sessions/{id}           xóa buổi (xóa mềm)
 */
@Tag(name = "9. Gia sư AI")
@RestController
@RequestMapping("/api/ai/sessions")
public class AiSessionController {

    private final AiSessionService sessions;
    private final AiFeedbackService feedback;

    public AiSessionController(AiSessionService sessions, AiFeedbackService feedback) {
        this.sessions = sessions;
        this.feedback = feedback;
    }

    @Operation(summary = "Bắt đầu buổi luyện với gia sư AI", description = """
            **Khi nào gọi:** người dùng chọn một chủ đề và bấm "Bắt đầu". Cần `Authorization: Bearer`.

            **Body:** `scenario` (bắt buộc, mã chủ đề), `correctionMode` (`IMMEDIATE` hoặc `END`, mặc định `END`), `mode` (`TURN`, mặc định; `HANDSFREE` chưa hỗ trợ).

            **Kết quả 201:** thông tin buổi (`session`, với `status = ACTIVE`), `openingLine` (câu AI nói trước), `suggestedPhrases` (mẫu câu gợi ý) và
            `remainingToday` (số buổi còn lại hôm nay). `session.countsForLevel` cho biết buổi này có được tính vào tiến độ lên trình độ không
            (mức chủ đề bằng hoặc cao hơn trình độ hiện tại của bạn).

            **Quy tắc:**
            - Mỗi người **một buổi đang chạy**. Đã có buổi chạy: `409 AI_SESSION_ACTIVE` (lấy buổi đó bằng `GET /api/ai/sessions`, buổi mới nhất ở đầu, rồi cho kết thúc).
            - Đang chờ ghép, đang nói với người lạ hoặc đang gọi bạn: `409 USER_BUSY`. Ngược lại, khi đang luyện AI thì tìm bạn luyện bị `409 AI_SESSION_ACTIVE`, và cuộc gọi bạn gọi tới bạn được ghi là bận.
            - **Hạn mức theo ngày** (tính theo giờ Việt Nam, đếm theo buổi): hết thì `429 AI_QUOTA_EXCEEDED`. Chỉ bị trừ khi buổi thật sự được tạo.
            - Buổi bị bỏ quên quá 30 phút (không có lượt nói nào) được server tự đóng thành `ABANDONED`.
            """)
    @ApiResponse(responseCode = "201", description = "Buổi đã bắt đầu.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR` (thiếu `scenario`, `correctionMode` hoặc `mode` sai giá trị) hoặc `MODE_NOT_SUPPORTED` (`HANDSFREE`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SCENARIO_NOT_FOUND`: không có chủ đề này hoặc đã bị ẩn.")
    @ApiResponse(responseCode = "409", description = "`AI_SESSION_ACTIVE` (đã có buổi đang chạy) hoặc `USER_BUSY` (đang chờ ghép, nói với người lạ hoặc gọi bạn).")
    @ApiResponse(responseCode = "429", description = "`AI_QUOTA_EXCEEDED`: đã dùng hết số buổi luyện AI hôm nay.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StartedSessionResponse start(@AuthenticationPrincipal AuthPrincipal principal, @RequestBody StartSessionRequest request) {
        return sessions.start(principal.userId(), request);
    }

    @Operation(summary = "Tiếp tục một buổi luyện cũ (gia sư nhớ ngữ cảnh)", description = """
            **Khi nào gọi:** người dùng mở một buổi cũ trong lịch sử và bấm "Tiếp tục". Cần `Authorization: Bearer`.

            **Body (tùy chọn):** `correctionMode` (`IMMEDIATE` hoặc `END`); bỏ trống thì giữ cách sửa lỗi của buổi cũ. Không gửi body cũng được.

            **Cách hoạt động:** server tạo một buổi **MỚI** cùng chủ đề (`session.resumedFromId` = mã buổi cũ) và gia sư **nhớ ngữ cảnh**: các lượt cuối của buổi cũ được đưa vào lịch sử hội thoại của gia sư.
            Buổi cũ **không đổi** (đã chấm điểm, đã cộng phút luyện), buổi mới có điểm, nhận xét và phút luyện **riêng** (chỉ tính phần bạn nói ở buổi mới) và **trừ hạn mức** như một buổi mới.
            Kết quả 201 giống `POST /api/ai/sessions`: `session`, `openingLine`, `suggestedPhrases`, `remainingToday`. `openingLine` là "Welcome back! Let's pick up where we left off." nối với câu cuối gia sư đã nói ở buổi cũ
            (nếu có): đọc to câu này bằng `TextToSpeech` rồi để người học nói tiếp như một buổi bình thường (WebSocket `/app/ai/say`).

            **Điều kiện:** buổi cũ là của bạn, chưa xóa, đã `ENDED` hoặc `ABANDONED`, và có ít nhất một lượt nói; mỗi buổi chỉ được tiếp tục **một lần** (muốn nối tiếp thì tiếp tục buổi mới nhất; buổi nối đã xóa thì tiếp tục lại buổi cũ được).
            Cùng các quy tắc "rảnh" và hạn mức như bắt đầu buổi mới.
            """)
    @ApiResponse(responseCode = "201", description = "Buổi mới đã bắt đầu, tiếp nối buổi cũ.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `correctionMode` sai giá trị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND` (không có buổi này, không phải của bạn hoặc đã xóa) hoặc `SCENARIO_NOT_FOUND` (chủ đề của buổi cũ đã bị ẩn).")
    @ApiResponse(responseCode = "409", description = "`AI_SESSION_ACTIVE` (đang có buổi chạy), `USER_BUSY`, `NOTHING_TO_RESUME` (buổi cũ không có lượt nói nào) hoặc `ALREADY_RESUMED` (buổi này đã được tiếp tục bằng một buổi khác).")
    @ApiResponse(responseCode = "429", description = "`AI_QUOTA_EXCEEDED`: đã dùng hết số buổi luyện AI hôm nay.")
    @PostMapping("/{id}/resume")
    @ResponseStatus(HttpStatus.CREATED)
    public StartedSessionResponse resume(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID id, @RequestBody(required = false) ResumeSessionRequest request) {
        return sessions.resume(principal.userId(), id, request);
    }

    @Operation(summary = "Lịch sử các buổi luyện với AI", description = """
            **Khi nào gọi:** mở màn lịch sử luyện với AI, và khi cuộn tới cuối để tải thêm. Cần `Authorization: Bearer`.

            **Kết quả:** `items` là các buổi **chưa bị xóa**, **mới nhất ở đầu** (kể cả buổi đang `ACTIVE` nếu có, luôn là buổi đầu tiên); `hasMore` cho biết còn buổi cũ hơn không.

            **Phân trang:** trang đầu không truyền `before`. Trang kế tiếp truyền `before` = `startedAt` của buổi **cuối** trang trước. `limit` từ 1 đến 50 (mặc định 20).
            """)
    @ApiResponse(responseCode = "200", description = "Một trang lịch sử (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` không nằm trong khoảng 1 đến 50, hoặc `before` không phải giờ hợp lệ.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public AiSessionPageResponse list(@AuthenticationPrincipal AuthPrincipal principal,
                                      @Parameter(description = "Giờ bắt đầu (ISO-8601, UTC) của buổi cuối trang trước; bỏ trống để lấy trang đầu.", example = "2026-11-06T14:00:00Z")
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before,
                                      @Parameter(description = "Số buổi mỗi trang (1 đến 50).", example = "20")
                                      @RequestParam(required = false) Integer limit) {
        return sessions.list(principal.userId(), before, limit);
    }

    @Operation(summary = "Xem lại một buổi luyện", description = """
            **Khi nào gọi:** người dùng mở một buổi trong lịch sử. Cần `Authorization: Bearer`. Trả thông tin buổi và các lượt hội thoại (`turns`) theo thứ tự,
            mỗi lượt có câu người học nói, lời đáp của AI và thẻ sửa lỗi (nếu có).
            """)
    @ApiResponse(responseCode = "200", description = "Chi tiết buổi.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, không phải của bạn, hoặc đã xóa.")
    @GetMapping("/{id}")
    public AiSessionDetailResponse detail(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID id) {
        return sessions.detail(principal.userId(), id);
    }

    @Operation(summary = "Kết thúc buổi luyện", description = """
            **Khi nào gọi:** người dùng bấm "Kết thúc". Cần `Authorization: Bearer`. Buổi chuyển `ACTIVE` thành `ENDED`, server chốt `turnCount` và `speakingSeconds`, cộng thời gian nói vào mục tiêu hôm nay và xếp việc chấm điểm.
            Sau đó gọi `GET /api/ai/sessions/{id}/feedback` để lấy bản nhận xét (có thể phải hỏi lại sau vài giây).
            **Gọi lặp lại an toàn:** buổi đã `ENDED` thì trả đúng buổi đó, không đổi gì (không cộng phút hay chấm điểm lần hai).
            """)
    @ApiResponse(responseCode = "200", description = "Buổi sau khi kết thúc.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, không phải của bạn, hoặc đã xóa.")
    @ApiResponse(responseCode = "409", description = "`SESSION_ABANDONED`: buổi đã tự đóng vì không hoạt động quá lâu.")
    @PostMapping("/{id}/end")
    public AiSessionResponse end(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID id) {
        return sessions.end(principal.userId(), id);
    }

    @Operation(summary = "Xóa một buổi luyện", description = """
            **Khi nào gọi:** người dùng xóa một buổi trong lịch sử. Cần `Authorization: Bearer`. Buổi biến mất khỏi lịch sử và nội dung hội thoại (câu nói, lời đáp, thẻ sửa lỗi) bị xóa;
            buổi vẫn được tính trong số phút và tiến độ. Buổi đang `ACTIVE` phải kết thúc trước. **Xóa lặp lại an toàn** (vẫn 204).
            """)
    @ApiResponse(responseCode = "204", description = "Đã xóa (hoặc đã xóa từ trước).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này hoặc không phải của bạn.")
    @ApiResponse(responseCode = "409", description = "`SESSION_ACTIVE`: buổi đang chạy, hãy kết thúc trước.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID id) {
        sessions.delete(principal.userId(), id);
    }

    @Operation(summary = "Bản nhận xét cuối buổi luyện", description = """
            **Khi nào gọi:** ngay sau khi kết thúc buổi, và để xem lại nhận xét của buổi cũ. Cần `Authorization: Bearer`.

            **Trạng thái (`status`):** `PENDING` server đang chấm (hỏi lại sau 1 đến 2 giây, tối đa vài chục giây); `OK` có điểm; `INSUFFICIENT` chưa đủ dữ liệu
            để chấm (cần tối thiểu 3 lượt nói và 40 từ hoặc 60 giây nói), buổi này không có điểm và không tính vào nâng trình độ; `FAILED` chưa chấm được (AI lỗi), không có điểm.

            **Điểm (khi `OK`):** `scoreTotal` 0-100 và bốn điểm thành phần `scoreGrammar` (35%), `scoreVocab` (25%), `scoreFluency` (25%), `scorePronunciation` (15%, chỉ là **ước lượng**, app nên ghi rõ).
            Điểm do **server** tính bằng công thức cố định (AI chỉ nhận xét), nên cùng một buổi luôn ra cùng điểm. Thành phần nào không đủ dữ liệu thì `null` và bị bỏ khỏi điểm tổng.
            `label` là xếp loại (`Xuất sắc`, `Rất tốt`, `Tốt`, `Khá`, `Cần cố gắng`); `deltaVsPrevious` là chênh lệch so với buổi trước (để hiện "+4 so với buổi trước").
            Kèm `errors` (lỗi cần sửa), `newWords`, `strengths`, `suggestion`, `wpm` (từ trên phút).
            """)
    @ApiResponse(responseCode = "200", description = "Bản nhận xét (kể cả `PENDING`, `INSUFFICIENT`, `FAILED`).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND`: không có buổi này, không phải của bạn, hoặc đã xóa.")
    @ApiResponse(responseCode = "409", description = "`SESSION_ACTIVE` (buổi chưa kết thúc) hoặc `SESSION_ABANDONED` (buổi tự đóng vì bỏ quên, không có nhận xét).")
    @GetMapping("/{id}/feedback")
    public AiFeedbackResponse feedback(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID id) {
        return feedback.get(principal.userId(), id);
    }
}
