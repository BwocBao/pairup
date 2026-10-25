package com.pairup.common.error;

import java.util.Map;

/**
 * Hình dạng JSON của MỌI lỗi trả về, để app chỉ cần đọc một định dạng. Ví dụ:
 *   {"code":"EMAIL_TAKEN","message":"Email đã được đăng ký","details":null}
 *   {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","details":{"password":"Mật khẩu tối thiểu..."}}
 *
 * - code   : mã lỗi ổn định để app xử lý.
 * - message: thông báo hiển thị cho người dùng.
 * - details: chỉ có khi sai dữ liệu nhập, là bản đồ "tên trường -> lý do sai" để app tô đỏ đúng ô nhập.
 */
public record ErrorResponse(String code, String message, Map<String, String> details) {
}
