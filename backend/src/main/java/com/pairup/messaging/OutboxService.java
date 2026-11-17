package com.pairup.messaging;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cổng DUY NHẤT để đưa một việc nền vào RabbitMQ. Gọi {@link #enqueue} TRONG cùng giao dịch lưu dữ liệu nghiệp vụ:
 * dòng outbox_event được ghi cùng lúc, nên việc chỉ tồn tại khi dữ liệu đã lưu (giao dịch lùi lại thì việc cũng biến mất).
 * Sau khi commit, một luồng nền gửi dòng đó sang RabbitMQ ngay; nếu bước này hỏng (RabbitMQ chết, server sập, hàng chờ gửi nhanh đầy)
 * thì {@link OutboxRelay} gửi bù. Xem docs/messaging.md.
 *
 * MANDATORY: gọi ngoài giao dịch là lỗi lập trình (mất đúng cái bảo đảm mà lớp này tồn tại để cho), nên Spring ném lỗi ngay.
 */
@Service
public class OutboxService {

    private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;
    private final OutboxRelay relay;
    private final Executor fastPath;

    public OutboxService(NamedParameterJdbcTemplate jdbc, JsonMapper json, OutboxRelay relay,
                         @Qualifier("outboxExecutor") Executor fastPath) {
        this.jdbc = jdbc;
        this.json = json;
        this.relay = relay;
        this.fastPath = fastPath;
    }

    /**
     * Ghi một việc cho hàng đợi {@code queue} (một hằng của {@link Queues}). {@code payload} là bản ghi (record) hoặc Map, được chuyển thành JSON.
     * Trả mã việc (eventId), cũng là messageId của tin gửi đi. Phải gọi trong giao dịch đang mở.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID enqueue(String queue, Object payload) {
        if (!Queues.ALL.contains(queue)) {
            throw new IllegalArgumentException("Hàng đợi không tồn tại: " + queue);
        }
        UUID eventId = UUID.randomUUID();
        String body = json.writeValueAsString(payload);
        Long id = jdbc.queryForObject(
                "INSERT INTO outbox_event (event_id, routing_key, payload) VALUES (:eventId, :queue, :payload) RETURNING id",
                new MapSqlParameterSource(Map.of("eventId", eventId, "queue", queue, "payload", body)),
                Long.class);
        long rowId = id;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    fastPath.execute(() -> relay.publishNow(rowId));
                } catch (RejectedExecutionException e) {
                    log.warn("Hàng chờ gửi nhanh đầy, việc {} sẽ được gửi bù trong vài giây", eventId);
                }
            }
        });
        return eventId;
    }
}
