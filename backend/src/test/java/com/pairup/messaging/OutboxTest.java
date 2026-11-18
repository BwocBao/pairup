package com.pairup.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.pairup.support.MessagingTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * Hộp thư đi (outbox) và việc gửi sang RabbitMQ thật: gửi nhanh sau commit, giao dịch lùi thì không có việc, gửi bù, gửi lỗi thì lùi giờ thử lại,
 * nhiều bản gửi bù cùng lúc không gửi trùng, dọn dòng cũ. Dùng report.triage làm hộp thư thử (chưa có worker).
 */
class OutboxTest extends MessagingTestBase {

    @Test
    void everyQueueAndItsDeadLetterQueueIsDeclared() {
        for (String q : Queues.ALL) {
            assertThat(rabbitAdmin.getQueueProperties(q)).as(q).isNotNull();
            assertThat(rabbitAdmin.getQueueProperties(Queues.dlq(q))).as(Queues.dlq(q)).isNotNull();
        }
    }

    @Test
    void enqueueOutsideATransactionIsRejected() {
        assertThatThrownBy(() -> outbox.enqueue(PROBE, Map.of("x", 1))).isInstanceOf(IllegalTransactionStateException.class);
        assertThat(jdbc.queryForObject("select count(*) from outbox_event", Integer.class)).isZero();
    }

    @Test
    void enqueueForUnknownQueueIsRejected() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> outbox.enqueue("khong.co", Map.of("x", 1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void committedEventIsPublishedImmediatelyAsPersistentMessageAndMarkedSent() {
        UUID eventId = tx.execute(s -> outbox.enqueue(PROBE, Map.of("hello", "world")));

        Message m = receive(PROBE, 5000);
        assertThat(m).as("tin phải tới hàng đợi mà không cần chờ gửi bù (gửi bù đã tắt trong test)").isNotNull();
        assertThat(body(m)).isEqualTo("{\"hello\":\"world\"}");
        assertThat(m.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        assertThat(m.getMessageProperties().getReceivedDeliveryMode()).as("RabbitMQ nhận tin ở chế độ persistent").isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(m.getMessageProperties().getContentType()).isEqualTo("application/json");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(statusOf(eventId)).isEqualTo("SENT"));
        assertThat(jdbc.queryForObject("select sent_at is not null from outbox_event where event_id = ?", Boolean.class, eventId)).isTrue();
    }

    @Test
    void rolledBackTransactionLeavesNoEventAndNoMessage() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            outbox.enqueue(PROBE, Map.of("hello", "world"));
            throw new IllegalStateException("nghiệp vụ lỗi sau khi ghi outbox");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("select count(*) from outbox_event", Integer.class)).isZero();
        assertThat(receive(PROBE, 800)).as("không được có tin cho dữ liệu đã lùi lại").isNull();
    }

    @Test
    void relayPublishesEventsThatWereNeverSentAndMarksThemSent() {
        UUID a = insertPending(PROBE, "{\"n\":1}");
        UUID b = insertPending(PROBE, "{\"n\":2}");

        assertThat(relay.relayDue()).isEqualTo(2);

        List<Message> got = receiveAll(PROBE, 500);
        // Outbox chỉ bảo đảm "ít nhất một lần", KHÔNG bảo đảm thứ tự giao (thử lại cũng làm đảo thứ tự), nên không đòi thứ tự ở đây.
        assertThat(got).extracting(OutboxTest::bodyOf).containsExactlyInAnyOrder("{\"n\":1}", "{\"n\":2}");
        assertThat(got).extracting(m -> m.getMessageProperties().getMessageId()).containsExactlyInAnyOrder(a.toString(), b.toString());
        assertThat(statusOf(a)).isEqualTo("SENT");
        assertThat(statusOf(b)).isEqualTo("SENT");
        assertThat(relay.relayDue()).as("không còn gì để gửi").isZero();
    }

    @Test
    void failedPublishKeepsEventPendingAndBacksOff() {
        UUID id = insertPending("khong.co.hang.doi.nay", "{\"n\":1}");

        assertThat(relay.relayDue()).isEqualTo(1);

        assertThat(statusOf(id)).isEqualTo("PENDING");
        Map<String, Object> row = jdbc.queryForMap("select attempts, last_error, next_attempt_at > now() as later from outbox_event where event_id = ?", id);
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat((String) row.get("last_error")).contains("khong.co.hang.doi.nay");
        assertThat(row.get("later")).as("chưa tới giờ thử lại").isEqualTo(true);
        assertThat(relay.relayDue()).as("chưa tới giờ nên lượt sau không đụng tới").isZero();
        assertThat(jdbc.queryForObject("select attempts from outbox_event where event_id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    void failedEventIsSentLaterOnceItIsDue() {
        UUID id = insertPending("khong.co.hang.doi.nay", "{\"n\":1}");
        relay.relayDue();
        // Sửa lại cho đúng hàng đợi (như thể cấu hình đã được khắc phục) và tua giờ thử lại về quá khứ.
        jdbc.update("update outbox_event set routing_key = ?, next_attempt_at = now() - interval '1 second' where event_id = ?", PROBE, id);

        assertThat(relay.relayDue()).isEqualTo(1);

        assertThat(statusOf(id)).isEqualTo("SENT");
        assertThat(jdbc.queryForObject("select last_error is null from outbox_event where event_id = ?", Boolean.class, id)).isTrue();
        assertThat(receive(PROBE, 2000)).isNotNull();
    }

    @Test
    void concurrentRelaysNeverPublishTheSameEventTwice() throws Exception {
        int total = 40;
        Set<UUID> ids = new java.util.HashSet<>();
        for (int i = 0; i < total; i++) {
            ids.add(insertPending(PROBE, "{\"n\":" + i + "}"));
        }
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    int handled = 0;
                    int n;
                    while ((n = relay.relayDue()) > 0) {
                        handled += n;
                    }
                    return handled;
                }));
            }
            go.countDown();
            int handled = 0;
            for (Future<Integer> f : futures) {
                handled += f.get(60, TimeUnit.SECONDS);
            }
            assertThat(handled).as("mỗi dòng được đúng một bản gửi bù lấy (FOR UPDATE SKIP LOCKED)").isEqualTo(total);
        } finally {
            pool.shutdownNow();
        }

        List<Message> got = receiveAll(PROBE, 500);
        assertThat(got).hasSize(total);
        Set<String> messageIds = got.stream().map(m -> m.getMessageProperties().getMessageId()).collect(Collectors.toSet());
        assertThat(messageIds).hasSize(total);
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where status = 'SENT'", Integer.class)).isEqualTo(total);
    }

    @Test
    void relaySkipsAnEventThatAnotherTransactionHasLocked() {
        UUID locked = insertPending(PROBE, "{\"n\":1}");
        UUID free = insertPending(PROBE, "{\"n\":2}");

        tx.executeWithoutResult(s -> {
            jdbc.queryForList("select id from outbox_event where event_id = ? for update", locked);
            // Chạy gửi bù ở luồng khác (giao dịch khác) trong lúc dòng "locked" đang bị khóa.
            ExecutorService other = Executors.newSingleThreadExecutor();
            try {
                // Hạn chờ 10 giây: nếu gửi bù chờ khóa thay vì bỏ qua (mất SKIP LOCKED), test phải ĐỎ chứ không được treo mãi.
                assertThat(other.submit(() -> relay.relayDue()).get(10, TimeUnit.SECONDS)).isEqualTo(1);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            } finally {
                other.shutdownNow();
            }
        });

        assertThat(statusOf(free)).isEqualTo("SENT");
        assertThat(statusOf(locked)).as("dòng đang bị khóa được bỏ qua, không chờ").isEqualTo("PENDING");
    }

    @Test
    void cleanupRemovesOnlyOldSentEvents() {
        UUID oldSent = insertPending(PROBE, "{}");
        UUID newSent = insertPending(PROBE, "{}");
        UUID oldPending = insertPending(PROBE, "{}");
        jdbc.update("update outbox_event set status = 'SENT', sent_at = ? where event_id = ?", Timestamp.from(java.time.Instant.now().minus(Duration.ofDays(8))), oldSent);
        jdbc.update("update outbox_event set status = 'SENT', sent_at = now() where event_id = ?", newSent);
        jdbc.update("update outbox_event set created_at = now() - interval '30 days' where event_id = ?", oldPending);

        int removed = cleanup.purge();

        assertThat(removed).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where event_id = ?", Integer.class, oldSent)).isZero();
        assertThat(statusOf(newSent)).isEqualTo("SENT");
        assertThat(statusOf(oldPending)).as("việc chưa gửi không bao giờ bị dọn").isEqualTo("PENDING");
    }

    @org.springframework.beans.factory.annotation.Autowired
    private OutboxCleanupJob cleanup;

    private static String bodyOf(Message m) {
        return body(m);
    }
}
