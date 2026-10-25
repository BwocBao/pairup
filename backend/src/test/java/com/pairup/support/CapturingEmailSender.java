package com.pairup.support;

import com.pairup.common.mail.EmailSender;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thay cho SmtpEmailSender trong test: KHÔNG gửi thật mà giữ lại mọi email để test đọc mã 6 số.
 * Có công tắc {@link #setFailing} để giả lập SMTP chết (kiểm tra đăng ký vẫn thành công khi gửi email lỗi).
 */
public class CapturingEmailSender implements EmailSender {

    public record Mail(String to, String subject, String body) {
        /** Mã 6 số trong nội dung email. */
        public String code() {
            Matcher m = Pattern.compile("\\b(\\d{6})\\b").matcher(body);
            if (!m.find()) {
                throw new IllegalStateException("Email không có mã 6 số: " + body);
            }
            return m.group(1);
        }
    }

    private final List<Mail> sent = new CopyOnWriteArrayList<>();
    private volatile boolean failing;

    @Override
    public void send(String to, String subject, String body) {
        if (failing) {
            throw new IllegalStateException("SMTP chết (giả lập trong test)");
        }
        sent.add(new Mail(to, subject, body));
    }

    public void setFailing(boolean failing) {
        this.failing = failing;
    }

    public void clear() {
        sent.clear();
        failing = false;
    }

    public List<Mail> to(String email) {
        return sent.stream().filter(m -> m.to().equals(email)).toList();
    }

    public int count(String email) {
        return to(email).size();
    }

    public int total() {
        return sent.size();
    }
}
