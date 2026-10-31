package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Báo mic/camera của mình trong phòng gọi, từng phần: trường nào không gửi (null) thì giữ nguyên. Phải gửi ít nhất một trong hai. */
public record MediaStatusRequest(
        @Schema(description = "Mic đang bật (true) hay tắt (false). Không gửi thì giữ nguyên.", nullable = true, example = "false")
        Boolean mic,
        @Schema(description = "Camera đang bật (true) hay tắt (false). Không gửi thì giữ nguyên.", nullable = true, example = "true")
        Boolean camera) {
}
