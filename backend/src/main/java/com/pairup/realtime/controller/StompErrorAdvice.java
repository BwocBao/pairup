package com.pairup.realtime.controller;

import com.pairup.common.error.ApiException;
import com.pairup.common.error.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * Xử lý lỗi cho các hàm @MessageMapping, tương đương GlobalExceptionHandler của HTTP. Lỗi xảy ra khi xử lý một tin (nội dung JSON
 * sai, vi phạm quy tắc nghiệp vụ...) được báo cho riêng người gửi ở kênh /user/queue/errors dưới dạng {code, message, details}
 * giống lỗi HTTP, và KẾT NỐI VẪN GIỮ NGUYÊN (không bị đóng chỉ vì một tin xấu).
 * App nên đăng ký /user/queue/errors ngay sau khi kết nối.
 *
 * Lỗi lạ (không lường trước) chỉ trả thông báo chung, chi tiết ghi vào log, không lộ nội bộ cho app.
 * Lưu ý: lỗi ở khâu XÁC THỰC/PHÂN QUYỀN (StompAuthException) không đi qua đây mà trả bằng khung ERROR và đóng kết nối.
 */
@ControllerAdvice
public class StompErrorAdvice {

    private static final Logger log = LoggerFactory.getLogger(StompErrorAdvice.class);

    @MessageExceptionHandler(ApiException.class)
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public ErrorResponse handleApi(ApiException e) {
        return new ErrorResponse(e.getCode(), e.getMessage(), null);
    }

    @MessageExceptionHandler(Exception.class)
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public ErrorResponse handleUnexpected(Exception e) {
        log.warn("Không xử lý được tin WebSocket: {}", e.toString());
        return new ErrorResponse("BAD_MESSAGE", "Tin gửi lên không hợp lệ", null);
    }
}
