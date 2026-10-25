package com.pairup.realtime.dto;

/** Nội dung app gửi tới /app/ping để thử kết nối. echo là chuỗi tùy ý (tối đa 200 ký tự), server trả lại nguyên văn. */
public record PingMessage(String echo) {
}
