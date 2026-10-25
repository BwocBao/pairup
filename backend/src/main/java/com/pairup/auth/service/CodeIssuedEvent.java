package com.pairup.auth.service;

import com.pairup.auth.entity.EmailCode.Purpose;
import java.time.Duration;

/**
 * Sự kiện "vừa cấp một mã, cần gửi email". EmailCodeService phát sự kiện này; CodeMailListener nhận và gửi.
 * Chứa mã GỐC trong bộ nhớ (không bao giờ ghi xuống CSDL hay log) cho tới khi email được gửi đi.
 */
public record CodeIssuedEvent(String email, String code, Purpose purpose, Duration validFor) {
}
