package com.pairup.common.config;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bật hai khả năng nền của Spring:
 * - @EnableAsync: cho phép chạy hàm gắn @Async ở luồng riêng (gửi email không làm API phải chờ SMTP chậm).
 * - @EnableScheduling: cho phép hàm gắn @Scheduled chạy định kỳ (dọn tài khoản chưa xác nhận).
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /**
     * Bể luồng riêng cho việc gửi email: tối đa 4 luồng và hàng chờ 100 việc. Có giới hạn để nếu SMTP chết,
     * các việc gửi không dồn lên vô hạn làm cạn bộ nhớ. Quá hàng chờ thì việc bị từ chối (chỉ mất một email,
     * người dùng bấm "gửi lại mã" được).
     * Sau này khi có RabbitMQ, việc gửi email sẽ chuyển sang hàng đợi "mail.send" (bền hơn, không mất khi sập).
     */
    @Bean("mailExecutor")
    public Executor mailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("mail-");
        executor.initialize();
        return executor;
    }
}
