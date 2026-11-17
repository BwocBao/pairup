package com.pairup.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.ai.worker.AiChatWorker;
import com.pairup.messaging.Queues;
import com.pairup.support.MessagingTestBase;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Worker hội thoại ai.chat chạy trên RabbitMQ thật với LLM giả: đường đi đầy đủ (outbox -> RabbitMQ -> worker -> ai_turn), xử lý lặp lại an toàn,
 * thử lại lỗi tạm thời, và chuyển sang thư chết khi lỗi vĩnh viễn hoặc hết số lần thử.
 */
class AiChatWorkerTest extends MessagingTestBase {

    @Autowired AiChatWorker worker;

    private void enqueueChat(UUID sessionId, int turn, String text) {
        tx.executeWithoutResult(s -> outbox.enqueue(Queues.AI_CHAT, Map.of("sessionId", sessionId.toString(), "turnIndex", turn, "learnerText", text)));
    }

    private int turnCount(UUID sessionId) {
        return jdbc.queryForObject("select count(*) from ai_turn where session_id = ?", Integer.class, sessionId);
    }

    private static Message chatMessage(UUID sessionId, int turn, String text) {
        String json = "{\"sessionId\":\"" + sessionId + "\",\"turnIndex\":" + turn + ",\"learnerText\":\"" + text + "\"}";
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build();
    }

    @Test
    void jobEnqueuedInATransactionEndsUpAsATurnWithTheReply() {
        UUID session = newAiSession();

        enqueueChat(session, 0, "I goes to school");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(turnCount(session)).isEqualTo(1));
        Map<String, Object> turn = jdbc.queryForMap("select * from ai_turn where session_id = ? and turn_index = 0", session);
        assertThat(turn.get("learner_text")).isEqualTo("I goes to school");
        assertThat(turn.get("ai_reply")).isEqualTo("Reply to: I goes to school");
        assertThat(turn.get("provider")).isEqualTo("FAKE");
        assertThat(turn.get("model_name")).isEqualTo("test-model");
        assertThat(turn.get("ttft_ms")).isEqualTo(5);
        assertThat(turn.get("latency_ms")).isEqualTo(10);
        assertThat(turn.get("tokens_in")).isEqualTo(3);
        assertThat(turn.get("tokens_out")).isEqualTo(4);
        assertThat(receive(Queues.dlq(Queues.AI_CHAT), 300)).as("việc thành công không được vào thư chết").isNull();
    }

    @Test
    void sameJobDeliveredTwiceCreatesOneTurnAndCallsTheLlmOnce() {
        UUID session = newAiSession();

        enqueueChat(session, 0, "Hello");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(turnCount(session)).isEqualTo(1));
        enqueueChat(session, 0, "Hello");          // RabbitMQ giao lặp, hoặc bên gửi gửi hai lần
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject("select count(*) from outbox_event where status = 'SENT'", Integer.class) == 2);
        // Việc thứ hai đã tới worker: chờ hàng đợi ai.chat trống hẳn rồi mới kết luận.
        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.AI_CHAT).getMessageCount() == 0);
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(turnCount(session)).isEqualTo(1));

        assertThat(llm.calls()).as("lượt đã có thì không tốn thêm một lần gọi LLM").isEqualTo(1);
    }

    @Test
    void twoWorkersRacingOnTheSameJobStillWriteOneRow() throws Exception {
        UUID session = newAiSession();
        llm.delay(300);                              // cả hai cùng qua bước "đã có chưa" rồi mới ghi: chỉ ON CONFLICT DO NOTHING cứu được
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> a = pool.submit(() -> {
                go.await();
                worker.onMessage(chatMessage(session, 0, "Hi"));
                return null;
            });
            Future<?> b = pool.submit(() -> {
                go.await();
                worker.onMessage(chatMessage(session, 0, "Hi"));
                return null;
            });
            go.countDown();
            a.get();
            b.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(llm.calls()).isEqualTo(2);
        assertThat(turnCount(session)).isEqualTo(1);
    }

    @Test
    void temporaryLlmFailureIsRetriedAndThenSucceeds() {
        UUID session = newAiSession();
        llm.failNext(2);

        enqueueChat(session, 0, "Hello");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(turnCount(session)).isEqualTo(1));
        assertThat(llm.calls()).as("2 lần lỗi + 1 lần được").isEqualTo(3);
        assertThat(receive(Queues.dlq(Queues.AI_CHAT), 300)).isNull();
    }

    @Test
    void jobThatKeepsFailingGoesToTheDeadLetterQueueAfterThreeAttempts() {
        UUID session = newAiSession();
        llm.alwaysFail();

        enqueueChat(session, 0, "Hello");

        Message dead = receive(Queues.dlq(Queues.AI_CHAT), 10000);
        assertThat(dead).as("việc lỗi mãi phải nằm ở ai.chat.dlq").isNotNull();
        assertThat(body(dead)).contains(session.toString()).contains("Hello");
        assertThat(llm.calls()).isEqualTo(3);
        assertThat(turnCount(session)).isZero();
        assertThat(rabbitAdmin.getQueueInfo(Queues.AI_CHAT).getMessageCount()).as("không được quay lại hàng đợi chính").isZero();
    }

    @Test
    void malformedJobGoesStraightToTheDeadLetterQueueWithoutCallingTheLlm() {
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT,
                MessageBuilder.withBody("không phải json".getBytes(StandardCharsets.UTF_8)).build());
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT,
                MessageBuilder.withBody("{\"sessionId\":\"abc\",\"turnIndex\":0,\"learnerText\":\"x\"}".getBytes(StandardCharsets.UTF_8)).build());
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT,
                MessageBuilder.withBody(("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"turnIndex\":-1,\"learnerText\":\"x\"}").getBytes(StandardCharsets.UTF_8)).build());
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT,
                MessageBuilder.withBody(("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"turnIndex\":0,\"learnerText\":\"  \"}").getBytes(StandardCharsets.UTF_8)).build());

        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.dlq(Queues.AI_CHAT)).getMessageCount() == 4);
        assertThat(llm.calls()).isZero();
    }

    @Test
    void jobForAMissingSessionGoesToTheDeadLetterQueueWithoutCallingTheLlm() {
        UUID noSuchSession = UUID.randomUUID();

        enqueueChat(noSuchSession, 0, "Hello");

        assertThat(receive(Queues.dlq(Queues.AI_CHAT), 10000)).isNotNull();
        assertThat(llm.calls()).as("buổi không tồn tại: không tốn lần gọi LLM nào").isZero();
    }

    @Test
    void speechMeasurementsFromTheAppAreStoredOnTheTurn() {
        UUID session = newAiSession();
        String json = "{\"sessionId\":\"" + session + "\",\"turnIndex\":0,\"learnerText\":\"Hello\",\"sttConfidence\":0.92,\"speakingSeconds\":4.5}";
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT, MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(turnCount(session)).isEqualTo(1));
        Map<String, Object> turn = jdbc.queryForMap("select stt_confidence, speaking_seconds from ai_turn where session_id = ?", session);
        assertThat(((Number) turn.get("stt_confidence")).doubleValue()).isEqualTo(0.92, org.assertj.core.api.Assertions.within(1e-6));
        assertThat(((Number) turn.get("speaking_seconds")).doubleValue()).isEqualTo(4.5, org.assertj.core.api.Assertions.within(1e-6));
    }

    @Test
    void speechMeasurementsAreOptional() {
        UUID session = newAiSession();

        enqueueChat(session, 0, "Hello");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(turnCount(session)).isEqualTo(1));
        Map<String, Object> turn = jdbc.queryForMap("select stt_confidence, speaking_seconds from ai_turn where session_id = ?", session);
        assertThat(turn.get("stt_confidence")).isNull();
        assertThat(turn.get("speaking_seconds")).isNull();
    }

    @Test
    void absurdSpeechMeasurementsGoStraightToTheDeadLetterQueue() {
        UUID session = newAiSession();
        for (String bad : new String[] {"\"sttConfidence\":1.5", "\"sttConfidence\":-0.1", "\"sttConfidence\":\"0.9\"", "\"speakingSeconds\":-1", "\"speakingSeconds\":601", "\"speakingSeconds\":\"fast\""}) {
            String json = "{\"sessionId\":\"" + session + "\",\"turnIndex\":0,\"learnerText\":\"Hello\"," + bad + "}";
            rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT, MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build());
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.dlq(Queues.AI_CHAT)).getMessageCount() == 6);
        assertThat(llm.calls()).isZero();
        assertThat(turnCount(session)).isZero();
    }
}
