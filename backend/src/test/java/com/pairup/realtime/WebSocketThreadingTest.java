package com.pairup.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.support.ChatTestBase;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Kiểm chứng LUỒNG (thread) xử lý tin STOMP. Lỗi từng gặp: Spring Boot tự gán "executor duy nhất" của ứng dụng cho kênh tin vào và kênh
 * tin ra, mà executor duy nhất đó lại là bộ bấm giờ nhịp tim MỘT luồng, nên tin của mọi người dùng phải xếp hàng trên một luồng
 * (và việc định kỳ @Scheduled cũng chạy chung luồng đó). Các test này giữ cho việc đó không quay lại.
 */
class WebSocketThreadingTest extends ChatTestBase {

    @Autowired ApplicationContext ctx;

    /** Ghi lại tên luồng xử lý (beforeHandle) và, tùy chọn, làm chậm tin có echo "slow". */
    private static final class Spy implements ExecutorChannelInterceptor {
        final Set<String> handlerThreads = ConcurrentHashMap.newKeySet();
        volatile long slowMs;

        @Override
        public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
            handlerThreads.add(Thread.currentThread().getName());
            if (slowMs > 0 && "/app/ping".equals(MessageHeaderAccessor.getAccessor(message, org.springframework.messaging.simp.SimpMessageHeaderAccessor.class)
                    .getDestination()) && new String((byte[]) message.getPayload()).contains("slow")) {
                try {
                    Thread.sleep(slowMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return message;
        }
    }

    private Spy spyOnInbound() {
        Spy spy = new Spy();
        ctx.getBean("clientInboundChannel", ExecutorSubscribableChannel.class).addInterceptor(spy);
        return spy;
    }

    @Test
    @DisplayName("Tin STOMP vào và ra dùng nhóm luồng RIÊNG (ws-msg-), không dùng bộ bấm giờ nhịp tim (ws-heartbeat-)")
    void stompChannelsUseDedicatedPool() {
        var heartbeat = ctx.getBean("wsHeartbeatScheduler", ThreadPoolTaskScheduler.class);
        var pool = ctx.getBean("applicationTaskExecutor", ThreadPoolTaskExecutor.class);

        assertThat(ctx.getBean("clientInboundChannelExecutor")).as("kênh vào").isSameAs(pool).isNotSameAs(heartbeat);
        assertThat(ctx.getBean("clientOutboundChannelExecutor")).as("kênh ra").isSameAs(pool).isNotSameAs(heartbeat);
        assertThat(pool.getThreadNamePrefix()).isEqualTo("ws-msg-");
        assertThat(pool.getMaxPoolSize()).as("nhiều hơn một luồng").isGreaterThan(1);
        assertThat(heartbeat.getPoolSize()).as("bộ bấm giờ nhịp tim vẫn đúng một luồng").isEqualTo(1);
    }

    @Test
    @DisplayName("Việc định kỳ (@Scheduled) chạy trên bộ lập lịch riêng, không chung luồng với nhịp tim")
    void scheduledJobsHaveTheirOwnScheduler() {
        var heartbeat = ctx.getBean("wsHeartbeatScheduler", ThreadPoolTaskScheduler.class);
        var scheduler = ctx.getBean("taskScheduler", ThreadPoolTaskScheduler.class);

        assertThat(scheduler).isNotSameAs(heartbeat);
        assertThat(scheduler.getThreadNamePrefix()).isEqualTo("scheduling-");
        assertThat(scheduler.getPoolSize()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("Một tin xử lý được chạy trên luồng ws-msg-, KHÔNG phải ws-heartbeat-")
    void handlersRunOnMessagePool() throws Exception {
        var acc = newVerifiedAccount();
        Spy spy = spyOnInbound();
        long uid = userId(acc.email());
        try (RawStomp ws = wsConnect(acc.accessToken())) {
            ws.subscribe("p", "/user/queue/pong");
            awaitSubscribed(uid, "/user/queue/pong", 1);
            ws.sendTo("/app/ping", "{\"echo\":\"x\"}");

            assertThat(ws.awaitFrame("MESSAGE", WAIT)).isNotNull();
        }

        assertThat(spy.handlerThreads).isNotEmpty()
                .allSatisfy(name -> assertThat(name).startsWith("ws-msg-").doesNotStartWith("ws-heartbeat-"));
    }

    @Test
    @DisplayName("Một tin xử lý chậm (3 giây) KHÔNG làm chậm tin của người khác: pong của người thứ hai về trong chưa tới 1,5 giây")
    void slowHandlerDoesNotBlockOtherUsers() throws Exception {
        var slowUser = newVerifiedAccount();
        var fastUser = newVerifiedAccount();
        Spy spy = spyOnInbound();
        spy.slowMs = 3_000;
        try (RawStomp slow = wsConnect(slowUser.accessToken()); RawStomp fast = wsConnect(fastUser.accessToken())) {
            slow.subscribe("p", "/user/queue/pong");
            fast.subscribe("p", "/user/queue/pong");
            awaitSubscribed(userId(slowUser.email()), "/user/queue/pong", 1);
            awaitSubscribed(userId(fastUser.email()), "/user/queue/pong", 1);

            slow.sendTo("/app/ping", "{\"echo\":\"slow\"}");
            Thread.sleep(300);                       // để tin chậm đã chiếm một luồng
            long start = System.nanoTime();
            fast.sendTo("/app/ping", "{\"echo\":\"fast\"}");
            var pong = fast.awaitFrame("MESSAGE", Duration.ofSeconds(5));
            long ms = (System.nanoTime() - start) / 1_000_000;

            assertThat(pong).isNotNull();
            assertThat(ms).as("pong của người thứ hai về sau %d ms", ms).isLessThan(1_500);
            assertThat(slow.awaitFrame("MESSAGE", Duration.ofSeconds(6))).as("tin chậm vẫn xử lý xong").isNotNull();
        } finally {
            spy.slowMs = 0;
        }
    }

    @Test
    @DisplayName("Nhịp tim vẫn đều khi có tin xử lý chậm: kết nối khai heart-beat không bị đóng")
    void heartbeatKeepsWorkingWhileHandlerIsSlow() throws Exception {
        var acc = newVerifiedAccount();
        Spy spy = spyOnInbound();
        spy.slowMs = 4_000;
        try (RawStomp ws = wsConnect(acc.accessToken())) {
            ws.subscribe("p", "/user/queue/pong");
            awaitSubscribed(userId(acc.email()), "/user/queue/pong", 1);
            ws.sendTo("/app/ping", "{\"echo\":\"slow\"}");

            await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(4)).until(ws::isOpen);
            assertThat(ws.awaitFrame("MESSAGE", Duration.ofSeconds(6))).isNotNull();
        } finally {
            spy.slowMs = 0;
        }
    }
}
