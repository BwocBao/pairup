package com.pairup.support;

import static org.awaitility.Awaitility.await;

import com.pairup.messaging.OutboxRelay;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nền cho test hàng đợi: RabbitMQ thật chạy chung cả bộ test nên MỖI test phải bắt đầu từ trạng thái sạch (xóa mọi tin ở mọi hàng đợi,
 * xóa bảng outbox_event, chờ "gửi nhanh" của test trước xong). Hàng đợi report.triage không có bộ nhận trong ngữ cảnh test mặc định (pairup.ml.mode=off) nên dùng làm "hộp thư thử":
 * test tự đọc tin ra để kiểm tra.
 */
public abstract class MessagingTestBase extends IntegrationTest {

    @Autowired protected RabbitTemplate rabbit;
    @Autowired protected OutboxService outbox;
    @Autowired protected OutboxRelay relay;
    @Autowired protected ProgrammableLlmClient llm;
    @Autowired protected PlatformTransactionManager transactionManager;
    @Autowired @Qualifier("outboxExecutor") protected Executor outboxExecutor;

    /** Hàng đợi chưa có worker, dùng để đọc tin ra kiểm tra. */
    protected static final String PROBE = Queues.REPORT_TRIAGE;

    protected TransactionTemplate tx;

    @BeforeEach
    void resetMessagingState() {
        tx = new TransactionTemplate(transactionManager);
        awaitOutboxIdle();
        for (String q : Queues.ALL) {
            rabbitAdmin.purgeQueue(q, false);
            rabbitAdmin.purgeQueue(Queues.dlq(q), false);
        }
        jdbc.execute("TRUNCATE TABLE outbox_event RESTART IDENTITY");
        llm.reset();
    }

    /** Chờ luồng "gửi nhanh" của test trước xử lý hết, để nó không gửi nhầm sang test này. */
    protected void awaitOutboxIdle() {
        ThreadPoolExecutor pool = ((ThreadPoolTaskExecutor) outboxExecutor).getThreadPoolExecutor();
        await().atMost(Duration.ofSeconds(10)).until(() -> pool.getActiveCount() == 0 && pool.getQueue().isEmpty());
    }

    /** Đọc một tin từ hàng đợi, chờ tối đa {@code millis}; null nếu không có. */
    protected Message receive(String queue, long millis) {
        return rabbit.receive(queue, millis);
    }

    /** Đọc hết tin hiện có trong hàng đợi (chờ {@code idleMillis} không thấy tin mới thì dừng). */
    protected List<Message> receiveAll(String queue, long idleMillis) {
        List<Message> out = new ArrayList<>();
        Message m;
        while ((m = rabbit.receive(queue, idleMillis)) != null) {
            out.add(m);
        }
        return out;
    }

    protected static String body(Message m) {
        return new String(m.getBody(), StandardCharsets.UTF_8);
    }

    /** Chèn thẳng một dòng outbox_event PENDING, như thể nó được ghi từ lâu mà chưa gửi. Trả eventId. */
    protected UUID insertPending(String routingKey, String payload) {
        UUID eventId = UUID.randomUUID();
        jdbc.update("insert into outbox_event (event_id, routing_key, payload, created_at) values (?, ?, ?, now() - interval '1 minute')",
                eventId, routingKey, payload);
        return eventId;
    }

    protected String statusOf(UUID eventId) {
        return jdbc.queryForObject("select status from outbox_event where event_id = ?", String.class, eventId);
    }

    /** Một buổi luyện AI hợp lệ (người dùng thật, kịch bản có sẵn trong V18) để worker ghi lượt vào. */
    protected UUID newAiSession() {
        Account user = newVerifiedAccount();
        String scenario = jdbc.queryForObject("select id from scenario order by id limit 1", String.class);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode)"
                + " values (?, ?, ?, 'A2', 'A2', true, 'TURN', 'END')", id, userId(user.email()), scenario);
        return id;
    }
}
