package com.pairup.ai.llm.gemini;

import java.time.LocalDate;

/**
 * Bộ đếm số lượt gọi Gemini trong ngày theo từng mô hình (ngày tính theo giờ Thái Bình Dương, như hạn mức của Google). Bản thật dùng Redis
 * ({@link RedisDailyCallCounter}) để đếm đúng kể cả khi chạy nhiều bản server; test dùng bản trong bộ nhớ.
 */
public interface DailyCallCounter {

    /** Tăng một và trả số lượt sau khi tăng. */
    long increment(String model, LocalDate day);

    /** Trả lại một lượt (khi lượt vừa đếm bị từ chối vì vượt ngân sách). */
    void decrement(String model, LocalDate day);
}
