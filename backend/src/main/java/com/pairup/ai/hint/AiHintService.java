package com.pairup.ai.hint;

import com.pairup.ai.dto.HintSuggestion;
import com.pairup.ai.hint.HintParser.InvalidHintException;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.SuggestReply;
import com.pairup.ai.llm.SuggestRequest;
import com.pairup.ai.service.AiCallLog;
import com.pairup.ai.service.AiConversationService;
import com.pairup.ai.service.AiConversationService.HintContext;
import com.pairup.common.error.ApiException;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Gợi ý "Tôi nên nói gì?" ({@code /app/ai/hint}). Mặc định nhờ AI ({@code hint.v1}) đọc câu gia sư vừa nói và gợi ý vài câu đáp đúng trình độ; mỗi lần như vậy tốn MỘT lượt gọi mô hình,
 * nên mỗi buổi chỉ dùng AI tối đa {@code pairup.ai.max-hints-per-session} lần (mặc định 5). Mọi trường hợp không dùng được AI (hết lần, AI lỗi, hết hạn mức, trả sai định dạng hai lần)
 * đều rơi về các mẫu câu có sẵn của kịch bản mà người học chưa dùng ({@code source = SCENARIO}): người học không bao giờ bị báo lỗi chỉ vì AI không gợi ý được.
 *
 * Việc chạy ở luồng nền riêng (gọi AI có thể mất vài giây, không được giữ luồng nhận tin WebSocket). Lỗi nghiệp vụ (buổi không có, đã kết thúc) trả về qua {@code onError}.
 */
@Service
public class AiHintService {

    private static final Logger log = LoggerFactory.getLogger(AiHintService.class);
    static final int ATTEMPTS = 2;

    /** Kết quả: {@code source} là AI hoặc SCENARIO. */
    public record Hint(String source, List<HintSuggestion> suggestions) {
    }

    private final AiConversationService conversation;
    private final LlmClient llm;
    private final HintParser parser;
    private final AiCallLog callLog;
    private final int maxWords;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(50), r -> {
        Thread t = new Thread(r, "ai-hint");
        t.setDaemon(true);
        return t;
    }, new ThreadPoolExecutor.CallerRunsPolicy());

    public AiHintService(AiConversationService conversation, LlmClient llm, HintParser parser, AiCallLog callLog, @Value("${pairup.ai.hint-max-words:15}") int maxWords) {
        this.conversation = conversation;
        this.llm = llm;
        this.parser = parser;
        this.callLog = callLog;
        this.maxWords = Math.max(3, maxWords);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    /** Lấy gợi ý ở luồng nền rồi gọi {@code onResult}; lỗi nghiệp vụ gọi {@code onError}. */
    public void hintAsync(Long me, UUID sessionId, Consumer<Hint> onResult, Consumer<ApiException> onError) {
        executor.execute(() -> {
            try {
                onResult.accept(hint(me, sessionId));
            } catch (ApiException e) {
                onError.accept(e);
            } catch (RuntimeException e) {
                log.error("Không lấy được gợi ý cho buổi {}", sessionId, e);
                onError.accept(new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không lấy được gợi ý lúc này, bạn thử lại sau"));
            }
        });
    }

    /** Đồng bộ (dùng ở luồng nền và trong test). */
    public Hint hint(Long me, UUID sessionId) {
        HintContext c = conversation.hintContext(me, sessionId);
        if (c.aiAllowed()) {
            List<HintSuggestion> ai = askAi(sessionId, c);
            if (!ai.isEmpty()) {
                return new Hint("AI", ai);
            }
        } else {
            callLog.record("HINT", "LIMIT", null, null, null, null);        // hết lượt dùng AI của buổi: không gọi mô hình
        }
        return new Hint("SCENARIO", c.unusedPhrases().stream().map(p -> new HintSuggestion(p, null)).toList());
    }

    /** Hỏi AI; danh sách rỗng nếu không dùng được (đã ghi log) để rơi về mẫu câu của kịch bản. */
    private List<HintSuggestion> askAi(UUID sessionId, HintContext c) {
        SuggestRequest request = new SuggestRequest(sessionId, c.level(), c.scenarioTitle(), c.previousAiLine(), maxWords);
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            SuggestReply reply;
            long started = System.nanoTime();
            try {
                reply = llm.suggest(request);
            } catch (RuntimeException e) {
                callLog.record("HINT", "ERROR", null, null, null, AiCallLog.since(started));
                log.warn("AI không gợi ý được cho buổi {} ({}), dùng mẫu câu của kịch bản", sessionId, e.toString());
                return List.of();
            }
            int latency = AiCallLog.since(started);
            try {
                List<HintSuggestion> parsed = parser.parse(reply.json());
                callLog.record("HINT", "OK", reply.provider(), reply.model(), reply.promptVersion(), latency);
                return parsed;
            } catch (InvalidHintException e) {
                callLog.record("HINT", "INVALID", reply.provider(), reply.model(), reply.promptVersion(), latency);
                log.warn("Gợi ý của AI sai định dạng (buổi {}, lần {}/{}): {}", sessionId, attempt, ATTEMPTS, e.getMessage());
            }
        }
        return List.of();
    }
}
