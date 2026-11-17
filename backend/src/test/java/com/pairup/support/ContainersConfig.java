package com.pairup.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * Khởi động PostgreSQL, Redis và RabbitMQ THẬT trong Docker cho test (Testcontainers), dùng đúng phiên bản như môi trường dev
 * (deploy/docker-compose.dev.yml). Test không đụng vào CSDL/Redis dev của bạn và không cần cài gì thêm ngoài Docker.
 *
 * @ServiceConnection: Spring Boot tự đọc địa chỉ và cổng ngẫu nhiên của container rồi gán vào cấu hình kết nối
 * (datasource, redis), nên không phải ghi số cổng vào đâu cả. Container chạy một lần cho cả bộ test (Spring giữ
 * một ngữ cảnh dùng chung), tắt khi test xong.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ContainersConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:16-alpine");
    }

    /** name = "redis": Redis không có lớp container riêng nên báo cho Spring biết đây là Redis. */
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    }

    /** RabbitMQ thật (hàng đợi việc nền, xem docs/messaging.md). Bản alpine nhẹ, không có giao diện quản trị (test không cần). */
    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitmq() {
        return new RabbitMQContainer("rabbitmq:3-alpine");
    }
}
