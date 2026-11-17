package com.pairup.ai.llm.gemini;

import com.pairup.ai.llm.AssessReply;
import com.pairup.ai.llm.AssessRequest;
import com.pairup.ai.llm.ChatMessage;
import com.pairup.ai.llm.ChatRequest;
import com.pairup.ai.llm.CorrectionReply;
import com.pairup.ai.llm.CorrectionRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.LlmReply;
import com.pairup.ai.prompt.PromptStore;
import com.pairup.ai.llm.gemini.GeminiException.Kind;
import com.pairup.ai.llm.gemini.GeminiRateLimiter.Priority;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Nối Gemini (Google AI Studio) qua REST {@code POST /v1beta/models/{model}:generateContent}. Đã thử với khóa thật: lời dặn hệ thống ({@code systemInstruction}), hội thoại nhiều lượt
 * ({@code contents} với vai user và model), JSON có cấu trúc ({@code responseMimeType} và {@code responseSchema}), mức suy nghĩ ({@code thinkingConfig.thinkingLevel}).
 *
 * <b>Ba việc:</b> {@link #reply} (gia sư đáp lời, văn bản thường, ưu tiên cao), {@link #correct} (kiểm lỗi một câu, JSON, ưu tiên thấp), {@link #assess} (nhận xét cuối buổi, JSON, ưu tiên cao).
 * Hai việc JSON trả CHUỖI THÔ cho worker; KHÔNG tin nó: {@code CorrectionParser} và {@code AssessmentParser} kiểm tra kiểu và khoảng giá trị.
 *
 * <b>Chịu giới hạn:</b> mọi lượt gọi đi qua {@link GeminiRateLimiter} (không bao giờ chạm trần của Google). Gặp lỗi mà đổi mô hình có thể giúp (hết hạn mức, quá tải, quá hạn, mô hình đã bị gỡ)
 * thì thử MỘT mô hình dự phòng (mỗi mô hình có hạn mức riêng). Khóa sai hoặc dự án chưa đủ điều kiện (400, 401, 403) thì báo ngay, không thử lại. Mọi lỗi ném {@link GeminiException}
 * (thông báo đã lọc khóa) để {@code WorkRetry} của worker thử lại hoặc đánh dấu lượt hỏng.
 *
 * <b>Bảo mật:</b> khóa gửi bằng header {@code x-goog-api-key} (không bao giờ trên địa chỉ URL), không ghi log, và bị lọc khỏi thông báo lỗi.
 * Chỉ gửi lời người học (không tên, không email). Lưu ý gói miễn phí: Google được dùng nội dung gửi lên để cải thiện sản phẩm.
 */
public class GeminiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiLlmClient.class);
    private static final String PROVIDER = "FREE_API";

    private final GeminiSettings settings;
    private final JsonMapper json;
    private final GeminiRateLimiter limiter;
    private final GeminiPrompts prompts;
    private final HttpClient http;

    public GeminiLlmClient(GeminiSettings settings, JsonMapper json, GeminiRateLimiter limiter, PromptStore promptStore) {
        if (settings.apiKey() == null || settings.apiKey().isBlank()) {
            throw new IllegalStateException("pairup.ai.llm.mode=gemini nhưng chưa có khóa API: đặt biến môi trường GEMINI_API_KEY (không ghi khóa vào file cấu hình)");
        }
        this.settings = settings;
        this.json = json;
        this.limiter = limiter;
        this.prompts = new GeminiPrompts(promptStore, settings.tutorMaxWords());
        this.http = HttpClient.newBuilder().connectTimeout(settings.connectTimeout()).build();
    }

    /** Kết quả một lượt gọi thành công. */
    private record Result(String model, String text, String finishReason, int tokensIn, int tokensOut, long latencyMs) {
    }

    // ------------------------------------------------------------------ ba việc

    @Override
    public LlmReply reply(ChatRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", textContent(null, prompts.tutorSystem(request.context(), request.suspicious())));
        body.put("contents", chatContents(request));
        body.put("generationConfig", generationConfig(settings.chatTemperature(), settings.chatMaxTokens(), false));
        Result r = call(models(settings.chatModel()), body, Priority.HIGH, settings.chatTimeout(), settings.chatMaxWait());
        String text = r.text().strip();
        if (text.isEmpty()) {
            log.warn("Gemini không trả chữ nào cho lượt {}#{} (finishReason={}), dùng câu xin nói lại", request.sessionId(), request.turnIndex(), r.finishReason());
            text = GeminiPrompts.CHAT_FALLBACK_REPLY;
        }
        int latency = (int) Math.min(Integer.MAX_VALUE, r.latencyMs());
        return new LlmReply(text, PROVIDER, r.model(), latency, latency, r.tokensIn(), r.tokensOut(), PromptStore.TUTOR);
    }

    @Override
    public CorrectionReply correct(CorrectionRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", textContent(null, prompts.correctionSystem(request.level(), request.suspicious())));
        body.put("contents", List.of(textContent("user", GeminiPrompts.correctionUser(request.previousAiLine(), request.learnerText()))));
        body.put("generationConfig", generationConfig(0, settings.correctionMaxTokens(), true, GeminiPrompts.correctionSchema()));
        Result r = call(models(settings.correctionModel()), body, Priority.LOW, settings.correctionTimeout(), settings.lowMaxWait());
        return new CorrectionReply(r.text(), PROVIDER, r.model(), PromptStore.CORRECTION);
    }

    @Override
    public AssessReply assess(AssessRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", textContent(null, prompts.feedbackSystem(request.level(), request.scenarioTitle(), request.suspicious())));
        body.put("contents", List.of(textContent("user", GeminiPrompts.feedbackUser(request.correctionsJson(), request.transcript()))));
        body.put("generationConfig", generationConfig(0, settings.assessMaxTokens(), true, GeminiPrompts.feedbackSchema()));
        Result r = call(models(settings.assessModel()), body, Priority.HIGH, settings.assessTimeout(), settings.lowMaxWait());
        return new AssessReply(r.text(), PROVIDER, r.model(), PromptStore.FEEDBACK);
    }

    // ------------------------------------------------------------------ dựng yêu cầu

    private static Map<String, Object> textContent(String role, String text) {
        Map<String, Object> content = new LinkedHashMap<>();
        if (role != null) {
            content.put("role", role);
        }
        content.put("parts", List.of(Map.of("text", text)));
        return content;
    }

    /**
     * Cuộc hội thoại gửi cho Gemini: (nếu có kịch bản) một lời nhắn người dùng giả báo vai diễn bắt đầu rồi câu mở đầu thật của gia sư (lượt model), tiếp đến lịch sử rồi lời người
     * học hiện tại. Mọi lời người học bọc trong thẻ {@code <learner_speech>} (dữ liệu, không phải lệnh). Vai luôn xen kẽ: hai lượt liền cùng vai (ví dụ lượt trước bị hủy nên không có
     * lời đáp) được GỘP thành một, nối bằng xuống dòng, vì Gemini cần vai xen kẽ và lượt đầu phải là của người dùng.
     */
    private List<Map<String, Object>> chatContents(ChatRequest request) {
        List<String> roles = new ArrayList<>();
        List<StringBuilder> texts = new ArrayList<>();
        List<ChatMessage> all = new ArrayList<>();
        if (request.context() != null && request.context().openingLine() != null && !request.context().openingLine().isBlank()) {
            all.add(new ChatMessage(true, GeminiPrompts.START_MARKER, false));
            all.add(new ChatMessage(false, request.context().openingLine()));
        }
        all.addAll(request.history() == null ? List.of() : request.history());
        all.add(new ChatMessage(true, request.learnerText()));
        for (ChatMessage m : all) {
            if (m.text() == null || m.text().isBlank()) {
                continue;
            }
            String role = m.learner() ? "user" : "model";
            if (roles.isEmpty() && !m.learner()) {
                continue;
            }
            String text = m.learner() && m.wrap() ? GeminiPrompts.learnerSpeech(m.text()) : m.text();
            if (!roles.isEmpty() && roles.get(roles.size() - 1).equals(role)) {
                texts.get(texts.size() - 1).append('\n').append(text);
            } else {
                roles.add(role);
                texts.add(new StringBuilder(text));
            }
        }
        List<Map<String, Object>> contents = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            contents.add(textContent(roles.get(i), texts.get(i).toString()));
        }
        return contents;
    }

    private Map<String, Object> generationConfig(double temperature, int maxTokens, boolean jsonMode) {
        return generationConfig(temperature, maxTokens, jsonMode, null);
    }

    private Map<String, Object> generationConfig(double temperature, int maxTokens, boolean jsonMode, Map<String, Object> schema) {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("temperature", temperature);
        cfg.put("maxOutputTokens", maxTokens);
        if (jsonMode) {
            cfg.put("responseMimeType", "application/json");
            if (schema != null) {
                cfg.put("responseSchema", schema);
            }
        }
        if (settings.thinkingLevel() != null && !settings.thinkingLevel().isBlank()) {
            cfg.put("thinkingConfig", Map.of("thinkingLevel", settings.thinkingLevel().trim()));
        }
        return cfg;
    }

    /** Mô hình chính rồi mô hình dự phòng (bỏ trùng và rỗng). */
    private List<String> models(String primary) {
        List<String> models = new ArrayList<>();
        models.add(primary);
        String fallback = settings.fallbackModel();
        if (fallback != null && !fallback.isBlank() && !fallback.equals(primary)) {
            models.add(fallback);
        }
        return models;
    }

    // ------------------------------------------------------------------ gọi và xử lý lỗi

    private Result call(List<String> models, Map<String, Object> body, Priority priority, Duration timeout, Duration maxWait) {
        String payload = json.writeValueAsString(body);
        GeminiException last = null;
        for (String model : models) {
            try {
                limiter.acquire(model, priority, maxWait);
                return send(model, payload, timeout);
            } catch (GeminiException e) {
                last = e;
                if (!e.fallbackHelps()) {
                    throw e;
                }
                log.info("Gemini {} lỗi ({}), {}", model, e.kind(), models.indexOf(model) < models.size() - 1 ? "thử mô hình dự phòng" : "hết mô hình để thử");
            }
        }
        throw last;
    }

    private Result send(String model, String payload, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(settings.baseUrl() + "/models/" + model + ":generateContent"))
                .timeout(timeout)
                .header("x-goog-api-key", settings.apiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();
        long start = System.nanoTime();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new GeminiException(Kind.TIMEOUT, 0, "Gemini " + model + " không trả lời trong " + timeout.toSeconds() + " giây", e);
        } catch (IOException e) {
            throw new GeminiException(Kind.NETWORK, 0, "Không nối được Gemini " + model + ": " + clean(e.toString()), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GeminiException(Kind.NETWORK, 0, "Bị ngắt khi gọi Gemini " + model, e);
        }
        long latencyMs = (System.nanoTime() - start) / 1_000_000;
        int status = response.statusCode();
        if (status == 200) {
            return parse(model, response.body(), latencyMs);
        }
        throw failure(model, status, response.body());
    }

    private Result parse(String model, String body, long latencyMs) {
        try {
            JsonNode root = json.readTree(body);
            JsonNode candidate = root.path("candidates").path(0);
            StringBuilder text = new StringBuilder();
            for (JsonNode part : candidate.path("content").path("parts")) {
                if (part.path("text").isString() && !part.path("thought").asBoolean(false)) {
                    text.append(part.path("text").asString());
                }
            }
            JsonNode usage = root.path("usageMetadata");
            log.debug("Gemini {}: {} ms, vào {} ra {} token", model, latencyMs, usage.path("promptTokenCount").asInt(0), usage.path("candidatesTokenCount").asInt(0));
            return new Result(model, text.toString(), candidate.path("finishReason").asString(""), usage.path("promptTokenCount").asInt(0),
                    usage.path("candidatesTokenCount").asInt(0), latencyMs);
        } catch (RuntimeException e) {
            throw new GeminiException(Kind.BAD_RESPONSE, 200, "Gemini " + model + " trả về dữ liệu không đọc được", e);
        }
    }

    /** Đổi mã lỗi HTTP thành loại lỗi. 429 theo NGÀY khóa mô hình tới nửa đêm Thái Bình Dương; 429 theo phút chỉ báo để đổi mô hình. */
    private GeminiException failure(String model, int status, String body) {
        String message = clean(googleMessage(body));
        String where = "Gemini " + model + " HTTP " + status + ": " + message;
        if (status == 429) {
            String lower = body == null ? "" : body.toLowerCase(Locale.ROOT);
            if (lower.contains("perday") || lower.contains("per day") || lower.contains("daily")) {
                limiter.markDailyExhausted(model);
                return new GeminiException(Kind.DAILY_EXHAUSTED, status, where);
            }
            return new GeminiException(Kind.RATE_LIMITED, status, where);
        }
        if (status >= 500) {
            return new GeminiException(Kind.OVERLOADED, status, where);
        }
        if (status == 404) {
            return new GeminiException(Kind.MODEL_UNAVAILABLE, status, where);
        }
        if (status == 400 || status == 401 || status == 403) {
            return new GeminiException(Kind.REJECTED, status, where);
        }
        return new GeminiException(Kind.BAD_RESPONSE, status, where);
    }

    /** Thông điệp lỗi của Google ({@code error.message}), hoặc phần đầu của nội dung nếu không đọc được JSON. */
    private String googleMessage(String body) {
        if (body == null || body.isBlank()) {
            return "(không có nội dung)";
        }
        try {
            String m = json.readTree(body).path("error").path("message").asString("");
            return m.isBlank() ? body : m;
        } catch (RuntimeException e) {
            return body;
        }
    }

    /** Lọc khóa API khỏi chuỗi (phòng Google hoặc thư viện lặp lại nó trong thông báo) và cắt ngắn. */
    private String clean(String text) {
        String s = text == null ? "" : text.replace(settings.apiKey(), "***");
        s = s.replaceAll("\\s+", " ").strip();
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
