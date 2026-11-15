package com.pairup.presence;

/** Người dùng vừa đổi công tắc "Hiện trạng thái online" (chỉ phát khi giá trị thật sự đổi). {@code visible = true} là bật. */
public record PresenceVisibilityChanged(Long userId, boolean visible) {
}
