package com.pairup.support;

import com.pairup.ai.llm.AssessReply;
import com.pairup.ai.llm.AssessRequest;
import com.pairup.ai.llm.ChatRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.LlmReply;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LLM giả cho test, điều khiển được: đếm số lần được gọi, cho lỗi theo ý (lỗi vài lần đầu, hoặc lỗi mãi), và làm chậm để dựng tình huống
 * hai worker xử lý cùng một việc. Thay thế bản FakeLlmClient trong ngữ cảnh test (@Primary, xem IntegrationTest.MailTestConfig).
 * Gọi {@link #reset()} trước mỗi test.
 */
public class ProgrammableLlmClient implements LlmClient {

    private final AtomicInteger calls = new AtomicInteger();
    private volatile int failuresLeft;
    private volatile boolean alwaysFail;
    private volatile long delayMillis;
    private volatile String replyText;

    /** Phần nhận xét cuối buổi (assess): đếm lần gọi, cho lỗi hệ thống, và dựng sẵn các câu trả lời THÔ lần lượt (để thử AI trả sai định dạng). */
    public static final String VALID_ASSESSMENT = "{\"vocab_appropriateness\":80,\"new_words\":[\"itinerary\"],\"strengths\":[\"Nói rõ ý\"],\"suggestion\":\"Luyện thêm thì quá khứ\"}";
    private final AtomicInteger assessCalls = new AtomicInteger();
    private volatile int assessFailuresLeft;
    private volatile boolean assessAlwaysFail;
    private final List<String> assessScript = new CopyOnWriteArrayList<>();
    private final List<AssessRequest> assessRequests = new CopyOnWriteArrayList<>();

    public void reset() {
        assessCalls.set(0);
        assessFailuresLeft = 0;
        assessAlwaysFail = false;
        assessScript.clear();
        assessRequests.clear();
        calls.set(0);
        replyText = null;
        failuresLeft = 0;
        alwaysFail = false;
        delayMillis = 0;
    }

    public int calls() {
        return calls.get();
    }

    /** n lần gọi kế tiếp ném lỗi, sau đó trả lời bình thường. */
    public void failNext(int n) {
        failuresLeft = n;
    }

    public void alwaysFail() {
        alwaysFail = true;
    }

    public void delay(long millis) {
        delayMillis = millis;
    }

    /** Mọi lời đáp hội thoại sau đó là đúng chuỗi này (để thử lời đáp nhiều câu); null thì về mặc định "Reply to: ...". */
    public void replyText(String text) {
        replyText = text;
    }

    public int assessCalls() {
        return assessCalls.get();
    }

    /** n lần assess kế tiếp ném lỗi hệ thống (như AI sập), sau đó trả bình thường. */
    public void failAssessNext(int n) {
        assessFailuresLeft = n;
    }

    public void alwaysFailAssess() {
        assessAlwaysFail = true;
    }

    /** Các lần assess kế tiếp trả lần lượt những chuỗi này (hết thì trả {@link #VALID_ASSESSMENT}). */
    public void assessReplies(String... replies) {
        assessScript.addAll(List.of(replies));
    }

    public List<AssessRequest> assessRequests() {
        return new ArrayList<>(assessRequests);
    }

    @Override
    public AssessReply assess(AssessRequest request) {
        assessCalls.incrementAndGet();
        assessRequests.add(request);
        if (assessAlwaysFail || assessFailuresLeft-- > 0) {
            throw new IllegalStateException("LLM giả: lỗi nhận xét theo yêu cầu của test");
        }
        String json = assessScript.isEmpty() ? VALID_ASSESSMENT : assessScript.remove(0);
        return new AssessReply(json, "FAKE", "test-model", "test-1");
    }

    @Override
    public LlmReply reply(ChatRequest request) {
        calls.incrementAndGet();
        if (delayMillis > 0) {
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (alwaysFail || failuresLeft-- > 0) {
            throw new IllegalStateException("LLM giả: lỗi theo yêu cầu của test");
        }
        String text = replyText != null ? replyText : "Reply to: " + request.learnerText();
        return new LlmReply(text, "FAKE", "test-model", 5, 10, 3, 4);
    }
}
