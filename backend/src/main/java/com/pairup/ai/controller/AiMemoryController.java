package com.pairup.ai.controller;

import com.pairup.ai.dto.AiMemoryResponse;
import com.pairup.ai.service.AiMemoryService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bộ nhớ gia sư AI (memory.v1): xem và xóa những gì gia sư nhớ về người học.
 *
 * Đường dẫn           Mô tả
 * GET    /api/ai/memory   xem bộ nhớ (chưa có thì các trường null/rỗng)
 * DELETE /api/ai/memory   xóa bộ nhớ
 */
@Tag(name = "9. Gia sư AI")
@RestController
@RequestMapping("/api/ai/memory")
public class AiMemoryController {

    private final AiMemoryService memory;

    public AiMemoryController(AiMemoryService memory) {
        this.memory = memory;
    }

    @Operation(summary = "Xem bộ nhớ của gia sư AI", description = """
            **Khi nào gọi:** màn "AI nhớ gì về bạn" (trong Quyền riêng tư). Cần `Authorization: Bearer`.

            **Bộ nhớ là gì:** sau mỗi buổi luyện có điểm, server nhờ AI gộp nhận xét buổi đó vào một bản ghi chú ngắn về người học (lỗi hay mắc, từ nên ôn, chủ đề thích). Lần luyện sau,
            gia sư đọc ghi chú này để cá nhân hóa (ví dụ tạo dịp cho bạn dùng lại từ còn yếu). Không lưu tên, địa chỉ, số điện thoại, email hay thông tin nhạy cảm.

            **Kết quả:** `enabled` (cài đặt "Cho AI nhớ buổi trước" đang bật không), `summary` (ghi chú bằng TIẾNG ANH), `frequentErrors`, `vocabToReview`, `interests`, `updatedAt`.
            Chưa có bộ nhớ thì `summary` và `updatedAt` là `null`, các danh sách rỗng (vẫn là 200). Bộ nhớ cập nhật SAU buổi luyện vài giây đến vài chục giây (việc chạy nền).
            """)
    @ApiResponse(responseCode = "200", description = "Bộ nhớ hiện tại (có thể trống).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public AiMemoryResponse get(@AuthenticationPrincipal AuthPrincipal principal) {
        return memory.get(principal.userId());
    }

    @Operation(summary = "Xóa bộ nhớ của gia sư AI", description = """
            **Khi nào gọi:** người dùng bấm "Xóa bộ nhớ". Cần `Authorization: Bearer`. Xóa toàn bộ ghi chú; buổi luyện kế tiếp gia sư bắt đầu như chưa biết gì về bạn.
            **Xóa lặp lại an toàn** (vẫn 204). Muốn gia sư ngừng ghi nhớ hẳn thì tắt "Cho AI nhớ buổi trước" ở cài đặt (`PUT /api/users/me/settings`, trường `aiMemoryEnabled`).
            """)
    @ApiResponse(responseCode = "204", description = "Đã xóa (hoặc vốn không có).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthPrincipal principal) {
        memory.delete(principal.userId());
    }
}
