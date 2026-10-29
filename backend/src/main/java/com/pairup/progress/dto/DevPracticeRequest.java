package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Khai báo "vừa luyện xong một buổi" (chỉ dùng khi phát triển). */
public record DevPracticeRequest(
        @Schema(description = "Loại buổi luyện: AI (cần topic) hoặc HUMAN (cần peerId).", allowableValues = {"AI", "HUMAN"}, example = "AI")
        @NotNull @Pattern(regexp = "AI|HUMAN", message = "kind phải là AI hoặc HUMAN")
        String kind,
        @Schema(description = "Chủ đề đã luyện, bắt buộc khi kind = AI (tối đa 100 ký tự). Bị bỏ qua khi kind = HUMAN.", nullable = true,
                example = "Gọi món ở nhà hàng")
        @Size(max = 100)
        String topic,
        @Schema(description = "Mã người dùng của người cùng luyện, bắt buộc khi kind = HUMAN (phải là người dùng đã xác nhận email, "
                + "khác chính mình). Bị bỏ qua khi kind = AI.", nullable = true, example = "7")
        Long peerId,
        @Schema(description = "Thời lượng buổi luyện, tính bằng giây (1 đến 7200). Dưới 30 giây không được tính vào mục tiêu.", example = "240")
        @NotNull @Min(1) @Max(7200)
        Integer seconds,
        @Schema(description = "Buổi luyện này đã diễn ra cách đây bao nhiêu NGÀY (0 đến 60; mặc định 0 = hôm nay). Dùng để dựng sẵn chuỗi ngày: "
                + "ví dụ gọi với 2, rồi 1, rồi 0 (mỗi lần đủ mục tiêu) thì có chuỗi 3 ngày. Nên gọi từ ngày CŨ đến ngày MỚI.",
                nullable = true, example = "0")
        @Min(0) @Max(60)
        Integer daysAgo) {
}
