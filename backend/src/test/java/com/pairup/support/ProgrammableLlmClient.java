package com.pairup.support;

import com.pairup.ai.llm.AssessReply;
import com.pairup.ai.llm.AssessRequest;
import com.pairup.ai.llm.ChatRequest;
import com.pairup.ai.llm.CorrectionReply;
import com.pairup.ai.llm.CorrectionRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.LlmReply;
import com.pairup.ai.llm.MemoryReply;
import com.pairup.ai.llm.MemoryRequest;
import com.pairup.ai.llm.SuggestReply;
import com.pairup.ai.llm.SuggestRequest;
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
    public static final String VALID_ASSESSMENT = "{\"vocab_score\":60,\"vocab_comment_vi\":\"Từ vựng cơ bản\",\"new_words\":[{\"word\":\"itinerary\",\"meaning_vi\":\"lịch trình\",\"example\":\"Here is my itinerary.\"},{\"word\":\"layover\",\"meaning_vi\":\"quá cảnh\",\"example\":\"I have a short layover.\"}],\"strengths_vi\":[\"Nói rõ ý\"],\"recurring_errors\":[{\"type\":\"article\",\"example\":\"I have reservation\",\"tip_vi\":\"Thêm a\"}],\"suggestion_vi\":\"Luyện thêm thì quá khứ\"}";
    private final AtomicInteger assessCalls = new AtomicInteger();
    private volatile int assessFailuresLeft;
    private volatile boolean assessAlwaysFail;
    private final List<String> assessScript = new CopyOnWriteArrayList<>();
    private final List<AssessRequest> assessRequests = new CopyOnWriteArrayList<>();

    /** Thẻ sửa lỗi (correct): mặc định "không có lỗi"; có thể dựng sẵn các câu trả lời THÔ lần lượt, cho lỗi hệ thống, làm chậm. */
    public static final String NO_ERROR = "{\"has_error\":false,\"error_count\":0,\"error_type\":null,\"corrected\":null,\"explanation_vi\":null,\"confidence\":0.9}";
    private final AtomicInteger correctCalls = new AtomicInteger();
    private volatile int correctFailuresLeft;
    private volatile boolean correctAlwaysFail;
    private volatile long correctDelayMillis;
    private final List<String> correctScript = new CopyOnWriteArrayList<>();
    private final List<CorrectionRequest> correctRequests = new CopyOnWriteArrayList<>();
    private final List<ChatRequest> chatRequests = new CopyOnWriteArrayList<>();

    /** Gợi ý (suggest): mặc định trả {@link #VALID_HINT}; đếm lần gọi, cho lỗi hệ thống, dựng sẵn các câu trả lời THÔ lần lượt. */
    public static final String VALID_HINT = "{\"suggestions\":[{\"text\":\"I would like a table for two, please.\",\"note_vi\":\"Đặt bàn\"},{\"text\":\"What do you recommend?\",\"note_vi\":\"Hỏi món\"},{\"text\":\"Could I see the menu?\",\"note_vi\":\"Xin thực đơn\"}]}";
    private final AtomicInteger suggestCalls = new AtomicInteger();
    private volatile boolean suggestAlwaysFail;
    private final List<String> suggestScript = new CopyOnWriteArrayList<>();
    private final List<SuggestRequest> suggestRequests = new CopyOnWriteArrayList<>();

    /** Bộ nhớ (memorize): mặc định trả {@link #VALID_MEMORY}; đếm lần gọi, cho lỗi hệ thống, dựng sẵn các câu trả lời THÔ lần lượt, làm chậm. */
    public static final String VALID_MEMORY = "{\"summary\":\"The learner likes travel and often forgets articles.\",\"frequent_errors\":[\"missing articles\"],\"vocab_to_review\":[\"itinerary\"],\"interests\":[\"travel\"]}";
    private final AtomicInteger memorizeCalls = new AtomicInteger();
    private volatile int memorizeFailuresLeft;
    private volatile boolean memorizeAlwaysFail;
    private volatile long memorizeDelayMillis;
    private final List<String> memorizeScript = new CopyOnWriteArrayList<>();
    private final List<MemoryRequest> memorizeRequests = new CopyOnWriteArrayList<>();

    /** Truyền luồng giả (replyStream): báo lần lượt các đoạn này (cách nhau {@code streamChunkDelay}); lỗi sau {@code failStreamAfter} đoạn nếu đặt. Không đặt thì như reply(): một đoạn. */
    private final List<String> streamChunks = new CopyOnWriteArrayList<>();
    private volatile int failStreamAfter = -1;
    private volatile long streamChunkDelayMillis;

    public void reset() {
        streamChunks.clear();
        failStreamAfter = -1;
        streamChunkDelayMillis = 0;
        suggestCalls.set(0);
        suggestAlwaysFail = false;
        suggestScript.clear();
        suggestRequests.clear();
        memorizeCalls.set(0);
        memorizeFailuresLeft = 0;
        memorizeAlwaysFail = false;
        memorizeDelayMillis = 0;
        memorizeScript.clear();
        memorizeRequests.clear();
        correctCalls.set(0);
        correctFailuresLeft = 0;
        correctAlwaysFail = false;
        correctDelayMillis = 0;
        correctScript.clear();
        correctRequests.clear();
        chatRequests.clear();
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

    /** Lời đáp hội thoại sau đó về theo các đoạn này (để thử cắt câu, ngắt giữa chừng, luồng đứt). */
    public void streamChunks(String... chunks) {
        streamChunks.addAll(List.of(chunks));
    }

    /** Luồng đứt (ném lỗi) sau khi đã báo n đoạn. */
    public void failStreamAfter(int n) {
        failStreamAfter = n;
    }

    /** Nghỉ giữa hai đoạn (mili giây): để người học kịp ngắt giữa lúc gia sư đang nói. */
    public void streamChunkDelay(long millis) {
        streamChunkDelayMillis = millis;
    }

    @Override
    public LlmReply replyStream(ChatRequest request, java.util.function.Consumer<String> onText) {
        if (streamChunks.isEmpty()) {
            return LlmClient.super.replyStream(request, onText);
        }
        calls.incrementAndGet();
        chatRequests.add(request);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < streamChunks.size(); i++) {
            if (i == failStreamAfter) {
                throw new IllegalStateException("LLM giả: luồng đứt sau " + i + " đoạn");
            }
            if (i > 0 && streamChunkDelayMillis > 0) {
                try {
                    Thread.sleep(streamChunkDelayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            onText.accept(streamChunks.get(i));
            all.append(streamChunks.get(i));
        }
        return new LlmReply(all.toString().strip(), "FAKE", "test-model", 1, 5, 3, 4, "test-1");
    }

    public int suggestCalls() {
        return suggestCalls.get();
    }

    public void alwaysFailSuggest() {
        suggestAlwaysFail = true;
    }

    /** Các lần suggest kế tiếp trả lần lượt những chuỗi này (hết thì trả {@link #VALID_HINT}). */
    public void suggestReplies(String... replies) {
        suggestScript.addAll(List.of(replies));
    }

    public List<SuggestRequest> suggestRequests() {
        return new ArrayList<>(suggestRequests);
    }

    @Override
    public SuggestReply suggest(SuggestRequest request) {
        suggestCalls.incrementAndGet();
        suggestRequests.add(request);
        if (suggestAlwaysFail) {
            throw new IllegalStateException("LLM giả: lỗi gợi ý theo yêu cầu của test");
        }
        return new SuggestReply(suggestScript.isEmpty() ? VALID_HINT : suggestScript.remove(0), "FAKE", "test-model", "test-1");
    }

    public int memorizeCalls() {
        return memorizeCalls.get();
    }

    public void failMemorizeNext(int n) {
        memorizeFailuresLeft = n;
    }

    public void alwaysFailMemorize() {
        memorizeAlwaysFail = true;
    }

    public void memorizeDelay(long millis) {
        memorizeDelayMillis = millis;
    }

    /** Các lần memorize kế tiếp trả lần lượt những chuỗi này (hết thì trả {@link #VALID_MEMORY}). */
    public void memorizeReplies(String... replies) {
        memorizeScript.addAll(List.of(replies));
    }

    public List<MemoryRequest> memorizeRequests() {
        return new ArrayList<>(memorizeRequests);
    }

    @Override
    public MemoryReply memorize(MemoryRequest request) {
        memorizeCalls.incrementAndGet();
        memorizeRequests.add(request);
        if (memorizeDelayMillis > 0) {
            try {
                Thread.sleep(memorizeDelayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (memorizeAlwaysFail || memorizeFailuresLeft-- > 0) {
            throw new IllegalStateException("LLM giả: lỗi bộ nhớ theo yêu cầu của test");
        }
        return new MemoryReply(memorizeScript.isEmpty() ? VALID_MEMORY : memorizeScript.remove(0), "FAKE", "test-model", "test-1");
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

    public int correctCalls() {
        return correctCalls.get();
    }

    public void failCorrectNext(int n) {
        correctFailuresLeft = n;
    }

    public void alwaysFailCorrect() {
        correctAlwaysFail = true;
    }

    public void correctDelay(long millis) {
        correctDelayMillis = millis;
    }

    /** Các lần correct kế tiếp trả lần lượt những chuỗi này (hết thì trả {@link #NO_ERROR}). */
    public void correctReplies(String... replies) {
        correctScript.addAll(List.of(replies));
    }

    /** Thẻ "có lỗi" hợp lệ với độ tin cậy cho trước. */
    public static String errorCard(double confidence) {
        return "{\"has_error\":true,\"error_count\":1,\"error_type\":\"GRAMMAR\",\"corrected\":\"I went home\",\"explanation_vi\":\"Quá khứ của go là went\",\"confidence\":" + confidence + "}";
    }

    public List<CorrectionRequest> correctRequests() {
        return new ArrayList<>(correctRequests);
    }

    /** Các yêu cầu hội thoại mà LLM đã nhận (lời người học đã qua PromptGuard). */
    public List<ChatRequest> chatRequests() {
        return new ArrayList<>(chatRequests);
    }

    @Override
    public CorrectionReply correct(CorrectionRequest request) {
        correctCalls.incrementAndGet();
        correctRequests.add(request);
        if (correctDelayMillis > 0) {
            try {
                Thread.sleep(correctDelayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (correctAlwaysFail || correctFailuresLeft-- > 0) {
            throw new IllegalStateException("LLM giả: lỗi kiểm lỗi theo yêu cầu của test");
        }
        String json = correctScript.isEmpty() ? NO_ERROR : correctScript.remove(0);
        return new CorrectionReply(json, "FAKE", "test-model", "test-1");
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
        chatRequests.add(request);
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
        return new LlmReply(text, "FAKE", "test-model", 5, 10, 3, 4, "test-1");
    }
}
