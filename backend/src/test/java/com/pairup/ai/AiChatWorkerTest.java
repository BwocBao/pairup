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
 * Worker hội thoại ai.chat chạy trên RabbitMQ thật với LLM giả. Lượt nói đã được LƯU từ trước (reply_status = PENDING, như AiConversationService.say làm);
 * worker chỉ điền lời đáp. Kiểm tra: đường đi đầy đủ (outbox -> RabbitMQ -> worker -> ai_turn), xử lý lặp lại an toàn, thử lại lỗi tạm thời,
 * chuyển sang thư chết khi lỗi vĩnh viễn hoặc hết số lần thử (lúc đó lượt FAILED, lời người học vẫn còn), và buổi đã xóa.
 */
class AiChatWorkerTest extends MessagingTestBase {

    @Autowired AiChatWorker worker;

    /** Lưu một lượt đang chờ AI (như say()), chưa xếp việc. */
    private void pendingTurn(UUID session, int turn, String text) {
        jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, reply_status) values (?, ?, ?, 'PENDING')", session, turn, text);
    }

    private void enqueueChat(UUID sessionId, int turn) {
        tx.executeWithoutResult(s -> outbox.enqueue(Queues.AI_CHAT, Map.of("sessionId", sessionId.toString(), "turnIndex", turn)));
    }

    private static Message chatMessage(UUID sessionId, int turn) {
        String json = "{\"sessionId\":\"" + sessionId + "\",\"turnIndex\":" + turn + "}";
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build();
    }

    private String status(UUID session, int turn) {
        return jdbc.queryForObject("select reply_status from ai_turn where session_id = ? and turn_index = ?", String.class, session, turn);
    }

    private void awaitStatus(UUID session, int turn, String expected) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(status(session, turn)).isEqualTo(expected));
    }

    @Test
    void jobEnqueuedInATransactionFillsInTheReplyOfTheSavedTurn() {
        UUID session = newAiSession();
        pendingTurn(session, 0, "I goes to school");

        enqueueChat(session, 0);

        awaitStatus(session, 0, "DONE");
        Map<String, Object> turn = jdbc.queryForMap("select * from ai_turn where session_id = ? and turn_index = 0", session);
        assertThat(turn.get("learner_text")).as("lời người học giữ nguyên").isEqualTo("I goes to school");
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
    void sameJobDeliveredTwiceCallsTheLlmOnceAndKeepsTheFirstReply() {
        UUID session = newAiSession();
        pendingTurn(session, 0, "Hello");

        enqueueChat(session, 0);
        awaitStatus(session, 0, "DONE");
        enqueueChat(session, 0);          // RabbitMQ giao lặp, hoặc bên gửi gửi hai lần
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject("select count(*) from outbox_event where status = 'SENT'", Integer.class) == 2);
        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.AI_CHAT).getMessageCount() == 0);
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(status(session, 0)).isEqualTo("DONE"));

        assertThat(llm.calls()).as("lượt đã đáp thì không tốn thêm một lần gọi LLM").isEqualTo(1);
    }

    @Test
    void twoWorkersRacingOnTheSameJobStillFillTheReplyOnce() throws Exception {
        UUID session = newAiSession();
        pendingTurn(session, 0, "Hi");
        llm.delay(300);                              // cả hai cùng qua bước "còn PENDING" rồi mới ghi: chỉ câu UPDATE có điều kiện cứu được
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> a = pool.submit(() -> {
                go.await();
                worker.onMessage(chatMessage(session, 0));
                return null;
            });
            Future<?> b = pool.submit(() -> {
                go.await();
                worker.onMessage(chatMessage(session, 0));
                return null;
            });
            go.countDown();
            a.get();
            b.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(llm.calls()).isEqualTo(2);
        assertThat(status(session, 0)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("select count(*) from ai_turn where session_id = ?", Integer.class, session)).isEqualTo(1);
    }

    @Test
    void temporaryLlmFailureIsRetriedAndThenSucceeds() {
        UUID session = newAiSession();
        pendingTurn(session, 0, "Hello");
        llm.failNext(2);

        enqueueChat(session, 0);

        awaitStatus(session, 0, "DONE");
        assertThat(llm.calls()).as("2 lần lỗi + 1 lần được").isEqualTo(3);
        assertThat(receive(Queues.dlq(Queues.AI_CHAT), 300)).isNull();
    }

    @Test
    void jobThatKeepsFailingGoesToTheDeadLetterQueueAndTheTurnIsMarkedFailedButKeepsTheLearnersWords() {
        UUID session = newAiSession();
        pendingTurn(session, 0, "Hello");
        llm.alwaysFail();

        enqueueChat(session, 0);

        Message dead = receive(Queues.dlq(Queues.AI_CHAT), 10000);
        assertThat(dead).as("việc lỗi mãi phải nằm ở ai.chat.dlq").isNotNull();
        assertThat(body(dead)).contains(session.toString());
        assertThat(llm.calls()).isEqualTo(3);
        awaitStatus(session, 0, "FAILED");
        assertThat(jdbc.queryForObject("select learner_text from ai_turn where session_id = ?", String.class, session)).as("lời người học không mất").isEqualTo("Hello");
        assertThat(jdbc.queryForObject("select ai_reply is null from ai_turn where session_id = ?", Boolean.class, session)).isTrue();
        assertThat(rabbitAdmin.getQueueInfo(Queues.AI_CHAT).getMessageCount()).as("không được quay lại hàng đợi chính").isZero();
    }

    @Test
    void malformedJobGoesStraightToTheDeadLetterQueueWithoutCallingTheLlm() {
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT, MessageBuilder.withBody("không phải json".getBytes(StandardCharsets.UTF_8)).build());
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT, MessageBuilder.withBody("{\"sessionId\":\"abc\",\"turnIndex\":0}".getBytes(StandardCharsets.UTF_8)).build());
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT,
                MessageBuilder.withBody(("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"turnIndex\":-1}").getBytes(StandardCharsets.UTF_8)).build());
        rabbit.send(Queues.WORK_EXCHANGE, Queues.AI_CHAT,
                MessageBuilder.withBody(("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"turnIndex\":\"0\"}").getBytes(StandardCharsets.UTF_8)).build());

        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.dlq(Queues.AI_CHAT)).getMessageCount() == 4);
        assertThat(llm.calls()).isZero();
    }

    @Test
    void jobForAMissingTurnGoesToTheDeadLetterQueueWithoutCallingTheLlm() {
        UUID session = newAiSession();                // buổi có thật nhưng chưa có lượt nào

        enqueueChat(session, 0);
        enqueueChat(UUID.randomUUID(), 0);             // buổi không có

        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.dlq(Queues.AI_CHAT)).getMessageCount() == 2);
        assertThat(llm.calls()).as("lượt không tồn tại: không tốn lần gọi LLM nào").isZero();
    }

    @Test
    void aTurnOfADeletedSessionIsSkippedQuietly() {
        UUID session = newAiSession();
        pendingTurn(session, 0, "Hello");
        jdbc.update("update ai_session set deleted_at = now(), status = 'ENDED' where id = ?", session);
        jdbc.update("update ai_turn set learner_text = null where session_id = ?", session);     // xóa buổi xóa luôn lời người học

        enqueueChat(session, 0);
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject("select count(*) from outbox_event where status = 'SENT'", Integer.class) == 1);
        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.AI_CHAT).getMessageCount() == 0);
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(status(session, 0)).isEqualTo("PENDING"));

        assertThat(llm.calls()).isZero();
        assertThat(receive(Queues.dlq(Queues.AI_CHAT), 300)).as("buổi bị xóa là chuyện bình thường, không phải việc hỏng").isNull();
    }

    @Test
    void anAlreadyFailedTurnIsNotRetriedByALateDelivery() {
        UUID session = newAiSession();
        pendingTurn(session, 0, "Hello");
        jdbc.update("update ai_turn set reply_status = 'FAILED' where session_id = ?", session);

        enqueueChat(session, 0);
        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.AI_CHAT).getMessageCount() == 0);
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(status(session, 0)).isEqualTo("FAILED"));

        assertThat(llm.calls()).isZero();
    }
}
