package com.pairup.ai.controller;

import com.pairup.ai.dto.ScenarioResponse;
import com.pairup.ai.service.ScenarioService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Danh mục chủ đề luyện với gia sư AI (Module 4).
 *
 * Đường dẫn                                   Mô tả
 * GET /api/ai/scenarios/recommended           gợi ý theo mục tiêu và trình độ trong hồ sơ
 * GET /api/ai/scenarios?query=&amp;level=         tìm kiếm và chọn mức khó (kể cả dễ hơn trình độ)
 */
@Tag(name = "9. Gia sư AI")
@RestController
@RequestMapping("/api/ai/scenarios")
public class ScenarioController {

    private final ScenarioService scenarioService;

    public ScenarioController(ScenarioService scenarioService) {
        this.scenarioService = scenarioService;
    }

    @Operation(summary = "Chủ đề AI gợi ý cho tôi", description = """
            **Khi nào gọi:** mở màn "Luyện với AI" để hiện các chủ đề gợi ý. Cần `Authorization: Bearer`. Không có tham số: server tự đọc **trình độ** và **mục tiêu** từ hồ sơ.

            **Cách chọn:** chỉ chủ đề **bằng hoặc khó hơn** trình độ hiện tại (nên mọi chủ đề ở đây đều có `countsForLevel = true`). Chủ đề khớp mục tiêu trong hồ sơ
            xếp trước (khớp nhiều mục tiêu hơn xếp trước), rồi chủ đề sát trình độ hơn xếp trước. Mục tiêu chỉ quyết định **thứ tự**, không loại chủ đề: người chưa chọn
            mục tiêu vẫn nhận danh sách. Tối đa 10 chủ đề. Chủ đề đã bị admin ẩn không hiện.

            Muốn luyện chủ đề dễ hơn hoặc tìm theo từ khóa thì dùng `GET /api/ai/scenarios`.
            """)
    @ApiResponse(responseCode = "200", description = "Danh sách chủ đề (có thể rỗng nếu trình độ rất cao và chưa có chủ đề nào ở mức đó).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping("/recommended")
    public List<ScenarioResponse> recommended(@AuthenticationPrincipal AuthPrincipal principal) {
        return scenarioService.recommended(principal.userId());
    }

    @Operation(summary = "Tìm chủ đề luyện nói", description = """
            **Khi nào gọi:** người dùng tìm chủ đề theo từ khóa hoặc chọn mức khó ở màn chọn chủ đề. Cần `Authorization: Bearer`.

            Cả hai tham số đều **tùy chọn**; không gửi gì thì liệt kê tất cả chủ đề đang hiện (tối đa 50), sắp theo mức rồi theo tên.
            - `query`: từ khóa, không phân biệt hoa thường, tìm trong tên, bối cảnh và việc cần làm. Tối đa 80 ký tự.
            - `level`: một trong `A1`, `A2`, `B1`, `B2`, `C1`, `C2`. **Chọn được cả mức dễ hơn trình độ của bạn.**

            Mỗi chủ đề có `countsForLevel`: `false` nghĩa là mức chủ đề **dễ hơn** trình độ hiện tại, luyện được nhưng **không tính vào tiến độ lên trình độ**
            (app nên hiện nhãn "Không tính vào tiến độ lên trình độ").
            """)
    @ApiResponse(responseCode = "200", description = "Danh sách chủ đề khớp (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `level` không phải A1 đến C2, hoặc `query` dài quá 80 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public List<ScenarioResponse> search(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Parameter(description = "Từ khóa tìm kiếm (tên, bối cảnh, việc cần làm), tối đa 80 ký tự.", example = "airport")
            @RequestParam(required = false) String query,
            @Parameter(description = "Mức khó A1 đến C2.", example = "B1")
            @RequestParam(required = false) String level) {
        return scenarioService.search(principal.userId(), query, level);
    }
}
