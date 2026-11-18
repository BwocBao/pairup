package com.pairup.admin.metrics;

import com.pairup.admin.metrics.AdminAiMetricsRepository.ReplyStats;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.CallStats;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.Checks;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.Feedbacks;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.Latency;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.LlmCalls;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.Quota;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.Replies;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.Sessions;
import com.pairup.ai.service.AiQuota;
import com.pairup.common.error.ApiException;
import com.pairup.progress.service.GoalCalendar;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Theo dõi gia sư AI cho admin ({@code GET /api/admin/metrics/ai}): buổi luyện, lời đáp (lỗi, độ trễ, TTFT, token), kiểm lỗi, nhận xét cuối buổi, mô hình và phiên bản lời dặn đang dùng,
 * mức dùng hạn mức hôm nay. Phần lớn lấy từ CSDL ({@link AdminAiMetricsRepository}); số lượt gọi mô hình hôm nay lấy từ bộ đếm Redis của lớp nối Gemini.
 *
 * GIỚI HẠN cần nói thẳng: (1) <b>Chưa có circuit breaker</b> (đặc tả định có cùng lớp Ollama dự phòng): thay vào đó {@code models} cho thấy tỉ lệ dùng mô hình dự phòng cùng hãng.
 * (2) Gợi ý (hint.v1) và bộ nhớ (memory.v1) lấy từ nhật ký gọi mô hình ai_call_log (V27), nên chỉ có từ khi bảng này tồn tại. (3) Câu dưới 3 từ không gọi AI kiểm lỗi nhưng vẫn tính {@code done}.
 * (4) Số lượt gọi hôm nay đếm theo ngày Thái Bình Dương (như hạn mức của Google), khác ngày Việt Nam của các số liệu còn lại.
 */
@Service
public class AdminAiMetricsService {

    private static final Logger log = LoggerFactory.getLogger(AdminAiMetricsService.class);
    private static final ZoneId GOOGLE_ZONE = ZoneId.of("America/Los_Angeles");
    private static final String CALLS_PREFIX = "ai:llm:calls:";

    private final AdminAiMetricsRepository repository;
    private final GoalCalendar calendar;
    private final AiQuota quota;
    private final StringRedisTemplate redis;
    private final int dailyBudget;

    public AdminAiMetricsService(AdminAiMetricsRepository repository, GoalCalendar calendar, AiQuota quota, StringRedisTemplate redis,
                                 @Value("${pairup.ai.llm.gemini.daily-budget:450}") int dailyBudget) {
        this.repository = repository;
        this.calendar = calendar;
        this.quota = quota;
        this.redis = redis;
        this.dailyBudget = dailyBudget;
    }

    @Transactional(readOnly = true)
    public AdminAiMetricsResponse ai(Integer days) {
        int n = days == null ? AdminMetricsService.DEFAULT_DAYS : days;
        if (n < 1 || n > AdminMetricsService.MAX_DAYS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "days từ 1 đến " + AdminMetricsService.MAX_DAYS);
        }
        LocalDate today = calendar.today();
        Instant since = today.minusDays(n - 1L).atStartOfDay(calendar.zone()).toInstant();

        var s = repository.sessions(since);
        ReplyStats r = repository.replies(since);
        var c = repository.checks(since);
        var f = repository.feedbacks(since);
        var q = repository.quotaToday(today.atStartOfDay(calendar.zone()).toInstant(), quota.limit());
        return new AdminAiMetricsResponse(n,
                new Sessions(s.total(), s.active(), s.ended(), s.abandoned(), s.resumed(), s.learners(), oneDecimal(s.avgTurns())),
                new Replies(r.done(), r.failed(), r.cancelled(), rate(r.failed(), r.done() + r.failed()),
                        new Latency(oneDecimal(r.avgLatency()), oneDecimal(r.p50Latency()), oneDecimal(r.p95Latency())),
                        new Latency(oneDecimal(r.avgTtft()), oneDecimal(r.p50Ttft()), oneDecimal(r.p95Ttft())),
                        r.tokensIn(), r.tokensOut(), oneDecimal(r.tokensPerSecond())),
                new Checks(c.done(), c.failed(), c.pending(), rate(c.failed(), c.done() + c.failed())),
                new Feedbacks(f.ok(), f.insufficient(), f.failed(), rate(f.failed(), f.ok() + f.failed())),
                callStats(repository.calls("HINT", since)), callStats(repository.calls("MEMORY", since)),
                repository.models(since), repository.promptVersions(since),
                new Quota(q.sessions(), quota.limit(), q.usersAtLimit(), llmCallsToday()));
    }

    private static CallStats callStats(AdminAiMetricsRepository.CallCounts c) {
        long calls = c.ok() + c.invalid() + c.error();
        return new CallStats(calls, c.ok(), c.invalid(), c.error(), c.limited(), rate(c.invalid() + c.error(), calls),
                new Latency(oneDecimal(c.avgLatency()), oneDecimal(c.p50Latency()), oneDecimal(c.p95Latency())));
    }

    /** Số lượt gọi mô hình hôm nay (ngày Thái Bình Dương) theo từng mô hình, nhiều nhất trước. Redis lỗi thì rỗng (API vẫn trả 200). */
    private List<LlmCalls> llmCallsToday() {
        try {
            String day = LocalDate.now(GOOGLE_ZONE).toString();
            String pattern = CALLS_PREFIX + "*:" + day;
            List<String> keys = redis.execute((RedisCallback<List<String>>) connection -> {
                List<String> found = new ArrayList<>();
                try (Cursor<byte[]> cursor = connection.keyCommands().scan(ScanOptions.scanOptions().match(pattern).count(200).build())) {
                    while (cursor.hasNext()) {
                        found.add(new String(cursor.next(), StandardCharsets.UTF_8));
                    }
                }
                return found;
            });
            List<LlmCalls> out = new ArrayList<>();
            for (String key : keys == null ? List.<String>of() : keys) {
                String value = redis.opsForValue().get(key);
                if (value != null) {
                    String model = key.substring(CALLS_PREFIX.length(), key.length() - (":" + day).length());
                    out.add(new LlmCalls(model, Math.max(0, Long.parseLong(value)), dailyBudget));
                }
            }
            out.sort(Comparator.comparingLong(LlmCalls::calls).reversed().thenComparing(LlmCalls::model));
            return out;
        } catch (RuntimeException e) {
            log.warn("Không đọc được bộ đếm lượt gọi mô hình trong Redis: {}", e.toString());
            return List.of();
        }
    }

    /** Tỉ lệ từ 0 đến 1 làm tròn 3 chữ số; null nếu không có mẫu. */
    private static Double rate(long part, long total) {
        return total == 0 ? null : Math.round(part * 1000.0 / total) / 1000.0;
    }

    /** Làm tròn một chữ số thập phân; null giữ nguyên. */
    private static Double oneDecimal(Double value) {
        return value == null ? null : Math.round(value * 10) / 10.0;
    }
}
