package com.pairup.messaging;

import java.util.List;

/**
 * Tên các hàng đợi RabbitMQ của hệ thống (theo đặc tả, mục RabbitMQ). Mọi tin đi qua MỘT exchange loại direct ({@link #WORK_EXCHANGE}) với
 * routing key = tên hàng đợi; việc lỗi quá số lần thử bị chuyển sang exchange thư chết ({@link #DEAD_EXCHANGE}) và nằm ở "{tên}.dlq".
 * Mọi hàng đợi đều khai báo sẵn ở đây để hạ tầng thống nhất; report.triage chỉ có người nhận khi bật ml-service (pairup.ml.mode=http).
 * Test dùng report.triage làm hộp thư thử khi nó chưa có người nhận (xem MessagingTestBase).
 */
public final class Queues {

    public static final String WORK_EXCHANGE = "pairup.work";
    public static final String DEAD_EXCHANGE = "pairup.dlx";

    public static final String AI_CHAT = "ai.chat";
    public static final String AI_CORRECTION = "ai.correction";
    public static final String AI_FEEDBACK = "ai.feedback";
    public static final String AI_MEMORY = "ai.memory";
    public static final String REPORT_TRIAGE = "report.triage";

    /** Mọi hàng đợi việc (không gồm hàng thư chết). push.send (FCM) chưa chuyển sang đây: xem docs/messaging.md. */
    public static final List<String> ALL = List.of(AI_CHAT, AI_CORRECTION, AI_FEEDBACK, AI_MEMORY, REPORT_TRIAGE);

    private Queues() {
    }

    /** Tên hàng thư chết của một hàng đợi việc. */
    public static String dlq(String queue) {
        return queue + ".dlq";
    }
}
