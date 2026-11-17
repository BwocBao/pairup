package com.pairup.ai.llm.gemini;

import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.prompt.PromptStore;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bật lớp nối Gemini khi {@code pairup.ai.llm.mode=gemini} (biến môi trường AI_LLM_MODE). Mặc định vẫn là LLM giả ({@code FakeLlmClient}). Thiếu khóa API thì ứng dụng
 * KHÔNG khởi động (báo rõ cần GEMINI_API_KEY), thay vì chạy rồi lỗi từng lượt nói.
 */
@Configuration
@ConditionalOnProperty(name = "pairup.ai.llm.mode", havingValue = "gemini")
public class GeminiConfig {

    @Bean
    public GeminiSettings geminiSettings(
            @Value("${pairup.ai.llm.gemini.api-key:}") String apiKey,
            @Value("${pairup.ai.llm.gemini.base-url:" + GeminiSettings.DEFAULT_BASE_URL + "}") String baseUrl,
            @Value("${pairup.ai.llm.gemini.chat-model:gemini-3.5-flash-lite}") String chatModel,
            @Value("${pairup.ai.llm.gemini.correction-model:gemini-3.5-flash-lite}") String correctionModel,
            @Value("${pairup.ai.llm.gemini.assess-model:gemini-3.5-flash-lite}") String assessModel,
            @Value("${pairup.ai.llm.gemini.fallback-model:gemini-3.1-flash-lite}") String fallbackModel,
            @Value("${pairup.ai.llm.gemini.thinking-level:minimal}") String thinkingLevel,
            @Value("${pairup.ai.llm.gemini.chat-temperature:0.7}") double chatTemperature,
            @Value("${pairup.ai.llm.gemini.chat-max-tokens:200}") int chatMaxTokens,
            @Value("${pairup.ai.llm.gemini.correction-max-tokens:250}") int correctionMaxTokens,
            @Value("${pairup.ai.llm.gemini.assess-max-tokens:800}") int assessMaxTokens,
            @Value("${pairup.ai.llm.gemini.connect-timeout:PT5S}") Duration connectTimeout,
            @Value("${pairup.ai.llm.gemini.chat-timeout:PT25S}") Duration chatTimeout,
            @Value("${pairup.ai.llm.gemini.correction-timeout:PT25S}") Duration correctionTimeout,
            @Value("${pairup.ai.llm.gemini.assess-timeout:PT40S}") Duration assessTimeout,
            @Value("${pairup.ai.llm.gemini.rpm:12}") int rpm,
            @Value("${pairup.ai.llm.gemini.low-priority-reserve:4}") int lowPriorityReserve,
            @Value("${pairup.ai.llm.gemini.daily-budget:450}") int dailyBudget,
            @Value("${pairup.ai.llm.gemini.chat-max-wait:PT8S}") Duration chatMaxWait,
            @Value("${pairup.ai.llm.gemini.low-max-wait:PT30S}") Duration lowMaxWait,
            @Value("${pairup.ai.tutor-max-words:40}") int tutorMaxWords) {
        return new GeminiSettings(apiKey, baseUrl, chatModel, correctionModel, assessModel, fallbackModel, thinkingLevel,
                chatTemperature, chatMaxTokens, correctionMaxTokens, assessMaxTokens,
                connectTimeout, chatTimeout, correctionTimeout, assessTimeout,
                rpm, lowPriorityReserve, dailyBudget, Duration.ofSeconds(60), chatMaxWait, lowMaxWait, tutorMaxWords);
    }

    @Bean
    public GeminiRateLimiter geminiRateLimiter(GeminiSettings settings, StringRedisTemplate redis) {
        return new GeminiRateLimiter(settings, new RedisDailyCallCounter(redis), Clock.systemUTC());
    }

    @Bean
    public PromptStore promptStore() {
        return new PromptStore();
    }

    @Bean
    public LlmClient geminiLlmClient(GeminiSettings settings, JsonMapper json, GeminiRateLimiter limiter, PromptStore prompts) {
        return new GeminiLlmClient(settings, json, limiter, prompts);
    }
}
