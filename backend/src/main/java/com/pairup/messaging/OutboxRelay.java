package com.pairup.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Đẩy các dòng outbox_event sang RabbitMQ. Hai đường vào, cùng một cách làm:
 * - {@link #publishNow}: "gửi nhanh" cho đúng một dòng vừa commit (gọi từ OutboxService).
 * - {@link #run}: việc nền định kỳ quét các dòng PENDING đã đến giờ (gửi bù khi gửi nhanh hỏng, hoặc khi server sập giữa chừng).
 *
 * Cách làm: trong MỘT giao dịch, khóa dòng bằng {@code FOR UPDATE SKIP LOCKED} (nhiều bản server, hoặc "gửi nhanh" và "gửi bù", không
 * giành cùng một dòng; dòng đang bị khóa thì bỏ qua), gửi tin persistent với publisher confirm, CHỈ khi RabbitMQ báo đã nhận (và tin
 * tìm được hàng đợi) mới đánh dấu SENT. Gửi lỗi thì tăng attempts, ghi last_error và lùi giờ gửi lại (1, 2, 4... tối đa 60 giây).
 * Bảo đảm là "ít nhất một lần": nếu server sập sau khi RabbitMQ xác nhận mà trước khi commit thì dòng được gửi lại, nơi nhận phải
 * chịu được tin trùng (xem docs/messaging.md). Giữ khóa dòng trong lúc chờ xác nhận nghĩa là giao dịch mở tối đa pairup.outbox.confirm-timeout
 * (mặc định 5 giây) và chiếm một kết nối CSDL trong lúc đó; chấp nhận vì xác nhận thường chỉ mất vài mili giây.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    /** Quá số lần lỗi này thì mỗi lượt gửi lại ghi cảnh báo (dòng kẹt lâu, cần người xem last_error). */
    private static final int WARN_AFTER_ATTEMPTS = 10;
    private static final int MAX_BACKOFF_SECONDS = 60;
    private static final int MAX_ROUNDS_PER_RUN = 10;

    private static final String SELECT_DUE = """
            SELECT id, event_id, routing_key, payload, attempts FROM outbox_event
             WHERE status = 'PENDING' AND next_attempt_at <= now() AND created_at <= now() - make_interval(secs => :minAgeSeconds)
             ORDER BY id LIMIT :batch FOR UPDATE SKIP LOCKED""";
    private static final String SELECT_ONE = """
            SELECT id, event_id, routing_key, payload, attempts FROM outbox_event
             WHERE id = :id AND status = 'PENDING' FOR UPDATE SKIP LOCKED""";

    private record Pending(long id, UUID eventId, String routingKey, String payload, int attempts) {
    }

    private record InFlight(Pending row, CorrelationData correlation) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final RabbitTemplate rabbit;
    private final int batchSize;
    private final Duration minAge;
    private final Duration confirmTimeout;

    public OutboxRelay(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, RabbitTemplate rabbit,
                       @Value("${pairup.outbox.batch-size:50}") int batchSize,
                       @Value("${pairup.outbox.relay-min-age:PT3S}") Duration minAge,
                       @Value("${pairup.outbox.confirm-timeout:PT5S}") Duration confirmTimeout) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.rabbit = rabbit;
        this.batchSize = batchSize;
        this.minAge = minAge;
        this.confirmTimeout = confirmTimeout;
    }

    /** Điểm vào của lịch chạy: gửi bù. Không ném lỗi ra ngoài (lượt sau tự thử lại). */
    @Scheduled(fixedDelayString = "${pairup.outbox.relay-interval:PT2S}", initialDelayString = "${pairup.outbox.relay-initial-delay:PT10S}")
    public void run() {
        try {
            for (int round = 0; round < MAX_ROUNDS_PER_RUN; round++) {
                if (relayDue() < batchSize) {
                    return;
                }
            }
        } catch (RuntimeException e) {
            log.warn("Gửi bù hộp thư đi lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }

    /** Gửi một lượt các dòng đã đến giờ (tối đa batchSize). Trả số dòng đã lấy ra xử lý (gồm cả dòng gửi lỗi). */
    public int relayDue() {
        Integer handled = tx.execute(status -> {
            List<Pending> rows = jdbc.query(SELECT_DUE,
                    new MapSqlParameterSource("batch", batchSize).addValue("minAgeSeconds", minAge.toMillis() / 1000.0),
                    (rs, i) -> new Pending(rs.getLong("id"), rs.getObject("event_id", UUID.class), rs.getString("routing_key"),
                            rs.getString("payload"), rs.getInt("attempts")));
            publish(rows);
            return rows.size();
        });
        return handled == null ? 0 : handled;
    }

    /** "Gửi nhanh": gửi đúng dòng {@code id} nếu còn PENDING và chưa ai khóa. Không ném lỗi (đây là việc tối ưu; gửi bù lo phần còn lại). */
    public void publishNow(long id) {
        try {
            tx.executeWithoutResult(status -> {
                List<Pending> rows = jdbc.query(SELECT_ONE, new MapSqlParameterSource("id", id),
                        (rs, i) -> new Pending(rs.getLong("id"), rs.getObject("event_id", UUID.class), rs.getString("routing_key"),
                                rs.getString("payload"), rs.getInt("attempts")));
                publish(rows);
            });
        } catch (RuntimeException e) {
            log.warn("Gửi nhanh việc outbox id={} lỗi (gửi bù sẽ lo): {}", id, e.toString());
        }
    }

    /** Gửi các dòng đã khóa rồi cập nhật trạng thái từng dòng. Chạy trong giao dịch của người gọi. */
    private void publish(List<Pending> rows) {
        if (rows.isEmpty()) {
            return;
        }
        List<InFlight> inFlight = new ArrayList<>();
        for (Pending row : rows) {
            CorrelationData correlation = new CorrelationData(row.eventId().toString());
            try {
                rabbit.send(Queues.WORK_EXCHANGE, row.routingKey(), toMessage(row), correlation);
                inFlight.add(new InFlight(row, correlation));
            } catch (AmqpException e) {
                // Kết nối lỗi thì các dòng sau gần như chắc chắn lỗi theo: dừng ở đây, chúng giữ nguyên trạng thái và được thử lại ở lượt sau.
                markFailed(row, "Không gửi được: " + e.getMessage());
                break;
            }
        }
        long deadline = System.nanoTime() + confirmTimeout.toNanos();
        for (InFlight f : inFlight) {
            String error = awaitConfirm(f.correlation(), deadline);
            if (error == null) {
                jdbc.update("UPDATE outbox_event SET status = 'SENT', sent_at = now(), last_error = NULL WHERE id = :id",
                        new MapSqlParameterSource("id", f.row().id()));
            } else {
                markFailed(f.row(), error);
            }
        }
    }

    /** Chờ RabbitMQ xác nhận. Trả null nếu thành công; ngược lại trả lý do (không xác nhận, từ chối, hoặc không có hàng đợi nhận). */
    private String awaitConfirm(CorrelationData correlation, long deadlineNanos) {
        try {
            long remaining = Math.max(0, deadlineNanos - System.nanoTime());
            CorrelationData.Confirm confirm = correlation.getFuture().get(remaining, TimeUnit.NANOSECONDS);
            if (!confirm.isAck()) {
                return "RabbitMQ từ chối (nack): " + confirm.getReason();
            }
            if (correlation.getReturned() != null) {
                return "Không có hàng đợi nào nhận tin (routing key " + correlation.getReturned().getRoutingKey() + ")";
            }
            return null;
        } catch (TimeoutException e) {
            return "Quá hạn chờ RabbitMQ xác nhận";
        } catch (ExecutionException e) {
            return "Lỗi khi chờ xác nhận: " + e.getCause();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Bị ngắt khi chờ xác nhận";
        }
    }

    private void markFailed(Pending row, String error) {
        int delay = Math.min(MAX_BACKOFF_SECONDS, 1 << Math.min(row.attempts(), 6));
        String shortError = error.length() > 300 ? error.substring(0, 300) : error;
        jdbc.update("""
                UPDATE outbox_event SET attempts = attempts + 1, last_error = :error,
                       next_attempt_at = now() + make_interval(secs => :delay)
                 WHERE id = :id""",
                new MapSqlParameterSource("id", row.id()).addValue("error", shortError).addValue("delay", (double) delay));
        if (row.attempts() + 1 >= WARN_AFTER_ATTEMPTS) {
            log.warn("Việc outbox id={} (hàng đợi {}) đã lỗi {} lần liên tiếp, lỗi gần nhất: {}", row.id(), row.routingKey(), row.attempts() + 1, shortError);
        } else {
            log.info("Gửi việc outbox id={} (hàng đợi {}) lỗi, sẽ thử lại sau {} giây: {}", row.id(), row.routingKey(), delay, shortError);
        }
    }

    private static Message toMessage(Pending row) {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setContentEncoding("UTF-8");
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);     // còn sau khi RabbitMQ khởi động lại
        props.setMessageId(row.eventId().toString());              // nơi nhận dùng để nhận ra tin trùng
        return new Message(row.payload().getBytes(StandardCharsets.UTF_8), props);
    }
}
