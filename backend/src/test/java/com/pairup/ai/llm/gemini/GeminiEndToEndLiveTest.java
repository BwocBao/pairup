package com.pairup.ai.llm.gemini;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.AiSocket;
import com.pairup.support.Api;
import com.pairup.support.Json;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * THỬ CẢ HỆ THỐNG VỚI GEMINI THẬT, từ đầu đến cuối, qua HTTP và WebSocket THẬT tới một backend ĐANG CHẠY (cổng 8080) ở chế độ {@code AI_LLM_MODE=gemini}
 * và có dữ liệu mẫu ({@code DEMO_SEED=true}, tài khoản an@pairup.test). TẮT mặc định: mỗi lần chạy tốn khoảng 15 lượt gọi của hạn mức ngày và gửi các câu mẫu cho Google.
 * Bật: {@code mvnw test -Dtest=GeminiEndToEndLiveTest -Dpairup.live.e2e=true}. Kết quả (độ trễ từng lượt, thẻ sửa lỗi, nhận xét, điểm) in ra màn hình.
 */
@EnabledIfSystemProperty(named = "pairup.live.e2e", matches = "true")
class GeminiEndToEndLiveTest {

    private static final int PORT = 8080;
    private static final Duration WAIT = Duration.ofSeconds(60);

    private static long since(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }

    @Test
    void aWholeSessionWithTheRealTutor() throws Exception {
        Api api = new Api(PORT);
        Api.Resp login = api.post("/api/auth/login", Json.of("email", "an@pairup.test", "password", "Demo1234"));
        assertThat(login.status()).as(login.body()).isEqualTo(200);
        String token = login.at("$.accessToken");

        Api.Resp start = api.post("/api/ai/sessions", Json.of("scenario", "ordering_food", "correctionMode", "IMMEDIATE"), token);
        assertThat(start.status()).as(start.body()).isEqualTo(201);
        UUID session = UUID.fromString(start.at("$.session.id"));
        System.out.println("[E2E] buổi " + session + " | gia sư mở đầu: " + start.at("$.openingLine"));

        RawStomp raw = RawStomp.open(PORT);
        assertThat(raw.connect(token).command()).isEqualTo("CONNECTED");
        AiSocket ws = new AiSocket(raw);

        // 6 lượt thật; lượt 2, 3 và 6 có lỗi ngữ pháp cố ý; lượt 5 rất ngắn (không được gọi AI kiểm lỗi)
        List<String> turns = List.of(
                "Hello, I would like to see the menu please, and I am very hungry tonight.",
                "I want a chicken salad and a orange juice, because I do not eat meat today.",
                "How much it costs? I only have a small amount of money with me.",
                "Could I pay by card, please? I think that is easier for me this evening.",
                "Yes, thank you.",
                "Thank you very much for your help, the food was great but I goes home now.");
        long totalReplyMs = 0;
        for (int i = 0; i < turns.size(); i++) {
            long t0 = System.nanoTime();
            ws.say(session, turns.get(i), 0.9, 12.0, "t" + i);
            String ack = ws.awaitEvent("ACK", WAIT);
            long ackMs = since(t0);
            String firstSentence = ws.awaitEvent("REPLY_SENTENCE", WAIT);
            long firstMs = since(t0);
            String end = ws.awaitEvent("REPLY_END", WAIT);
            long endMs = since(t0);
            assertThat(ack).as("ACK lượt %d", i).isNotNull();
            assertThat(firstSentence).as("câu đầu lượt %d", i).isNotNull();
            assertThat(end).as("REPLY_END lượt %d", i).isNotNull();
            totalReplyMs += endMs;
            System.out.println("[E2E] lượt " + i + " | ACK " + ackMs + " ms | câu đầu " + firstMs + " ms | hết lời đáp " + endMs + " ms\n        người học: " + turns.get(i)
                    + "\n        gia sư:    " + JsonPath.read(end, "$.text"));
            Thread.sleep(8000);                       // người học thật đọc lời đáp và nghĩ một lúc rồi mới nói tiếp
        }
        for (int i = 0; i < 4; i++) {            // thẻ sửa lỗi có thể đến muộn (ưu tiên thấp, chờ cửa sổ giới hạn tốc độ): gom hết sau cả buổi
            String correction = ws.awaitEvent("CORRECTION", Duration.ofSeconds(40));
            if (correction == null) {
                break;
            }
            System.out.println("[E2E] sửa lỗi lượt " + JsonPath.read(correction, "$.turnIndex") + ": " + JsonPath.read(correction, "$.original") + "  =>  "
                    + JsonPath.read(correction, "$.corrected") + "  | " + JsonPath.read(correction, "$.explanationVi"));
        }
        System.out.println("[E2E] trung bình hết lời đáp: " + totalReplyMs / turns.size() + " ms");

        ws.hint(session);
        String hint = ws.awaitEvent("HINT", WAIT);
        assertThat(hint).isNotNull();
        System.out.println("[E2E] gợi ý (" + JsonPath.read(hint, "$.source") + "): " + JsonPath.read(hint, "$.suggestions"));

        long t0 = System.nanoTime();
        assertThat(api.post("/api/ai/sessions/" + session + "/end", null, token).status()).isEqualTo(200);
        Api.Resp feedback = null;
        for (int i = 0; i < 60; i++) {
            feedback = api.get("/api/ai/sessions/" + session + "/feedback", token);
            if (feedback.status() == 200 && !"PENDING".equals(feedback.at("$.status"))) {
                break;
            }
            Thread.sleep(1000);
        }
        System.out.println("[E2E] nhận xét sau " + since(t0) + " ms: " + feedback.body());
        assertThat(feedback.<String>at("$.status")).isEqualTo("OK");
        assertThat(feedback.<Integer>at("$.scoreTotal")).isBetween(0, 100);

        Api.Resp detail = api.get("/api/ai/sessions/" + session, token);
        System.out.println("[E2E] thẻ sửa lỗi đã lưu: " + detail.<List<Object>>at("$.turns[*].correction"));

        // bộ nhớ gia sư (memory.v1) được cập nhật NỀN sau nhận xét có điểm; kỹ năng so với tuần trước đọc từ ai_feedback
        String memory = null;
        for (int i = 0; i < 60 && memory == null; i++) {
            Api.Resp m = api.get("/api/ai/memory", token);
            if (m.status() == 200 && m.at("$.summary") != null) {
                memory = m.body();
            } else {
                Thread.sleep(1000);
            }
        }
        System.out.println("[E2E] bộ nhớ gia sư: " + memory);
        System.out.println("[E2E] kỹ năng so với tuần trước: " + api.get("/api/progress", token).<Object>at("$.skills"));

        // tiếp tục buổi vừa rồi: gia sư phải nhớ ngữ cảnh (đoán từ lời đáp)
        Api.Resp resumed = api.post("/api/ai/sessions/" + session + "/resume", null, token);
        assertThat(resumed.status()).as(resumed.body()).isEqualTo(201);
        UUID second = UUID.fromString(resumed.at("$.session.id"));
        System.out.println("[E2E] tiếp tục buổi " + second + " | câu mở đầu: " + resumed.at("$.openingLine"));
        long r0 = System.nanoTime();
        ws.say(second, "Yes, please. Can we talk again about what I ordered last time and the bill?", 0.9, 8.0, "r0");
        assertThat(ws.awaitEvent("ACK", WAIT)).isNotNull();
        String firstResumed = ws.awaitEvent("REPLY_SENTENCE", WAIT);
        long firstMs = since(r0);
        String endResumed = ws.awaitEvent("REPLY_END", WAIT);
        assertThat(endResumed).isNotNull();
        System.out.println("[E2E] sau khi tiếp tục | câu đầu " + firstMs + " ms | hết lời đáp " + since(r0) + " ms | gia sư: " + JsonPath.read(endResumed, "$.text")
                + " | (câu đầu: " + JsonPath.read(firstResumed, "$.text") + ")");
        assertThat(api.post("/api/ai/sessions/" + second + "/end", null, token).status()).isEqualTo(200);
        raw.close();
    }
}
