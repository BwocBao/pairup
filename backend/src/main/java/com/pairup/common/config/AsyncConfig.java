package com.pairup.common.config;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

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
     * Bộ lập lịch cho các việc @Scheduled (dọn tài khoản chưa xác nhận, quét kết nối WebSocket quá hạn hoặc chưa trình token...), 2 luồng.
     *
     * Phải có bean tên "taskScheduler" này: nếu không, Spring dùng chính bộ bấm giờ nhịp tim MỘT luồng (wsHeartbeatScheduler, vì
     * khi ứng dụng đã có một TaskScheduler thì Spring Boot không tự tạo cái riêng) làm bộ lập lịch cho cả các việc @Scheduled, và một
     * việc dọn dẹp chạy lâu sẽ làm trễ nhịp tim. Khi có nhiều TaskScheduler, @Scheduled chọn đúng bean tên "taskScheduler".
     */
    @Bean("taskScheduler")
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("scheduling-");
        return scheduler;
    }

    /**
     * Bể luồng riêng cho việc gửi email: tối đa 4 luồng và hàng chờ 100 việc. Có giới hạn để nếu SMTP chết,
     * các việc gửi không dồn lên vô hạn làm cạn bộ nhớ. Quá hàng chờ thì việc bị từ chối (chỉ mất một email,
     * người dùng bấm "gửi lại mã" được).
     * ĐÃ CÂN NHẮC VÀ CHỌN GIỮ cách này, không chuyển email sang RabbitMQ (kể cả khi đã có RabbitMQ cho gia sư AI): email chỉ chứa mã 6 số,
     * mất thì người dùng bấm "gửi lại mã"; RabbitMQ chết không được kéo theo cả đăng ký và quên mật khẩu; và khoảng hở giữa lúc commit lưu mã
     * với lúc gửi vẫn còn dù dùng hàng đợi nào. Đổi cách gửi sau này chỉ cần sửa phía sau EmailSender và CodeMailListener.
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

    /**
     * Bể luồng riêng cho việc gửi thông báo đẩy FCM (gọi mạng ra Firebase): 2 đến 4 luồng, hàng chờ 200. Có giới hạn để Firebase chậm
     * thì việc gửi không dồn vô hạn; quá hàng chờ thì bỏ bớt thông báo (xem PushService.sendToUser). Khai báo kiểu Executor (như mailExecutor)
     * để KHÔNG tính là AsyncTaskExecutor thứ hai, xem ghi chú ở WebSocketConfig.applicationTaskExecutor.
     */
    @Bean("pushExecutor")
    public Executor pushExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("push-");
        executor.initialize();
        return executor;
    }

    /**
     * Bể luồng cho "gửi nhanh" của hộp thư đi (OutboxService): ngay sau khi giao dịch commit, một luồng đẩy dòng vừa ghi sang RabbitMQ để việc nền
     * bắt đầu gần như tức thì. Chỉ 1 luồng, hàng chờ 500; đầy thì bỏ qua lượt gửi nhanh (không mất việc: dòng vẫn nằm trong outbox_event và
     * OutboxRelay gửi bù trong vài giây). Kiểu Executor vì lý do như mailExecutor.
     */
    @Bean("outboxExecutor")
    public Executor outboxExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("outbox-");
        executor.initialize();
        return executor;
    }
}
