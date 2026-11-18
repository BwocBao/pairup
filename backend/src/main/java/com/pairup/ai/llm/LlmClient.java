package com.pairup.ai.llm;

/**
 * Cổng gọi mô hình ngôn ngữ (LLM) của gia sư AI. Worker chỉ biết giao diện này, nên đổi nhà cung cấp (API miễn phí, Ollama) hay dùng bản giả
 * khi thử đều không phải sửa worker. Hiện chỉ có {@link FakeLlmClient}; bản thật làm ở bước nối LLM.
 */
public interface LlmClient {

    /** Sinh lời đáp của gia sư cho một lượt nói. Ném lỗi (RuntimeException) khi mô hình lỗi hoặc quá hạn; worker sẽ thử lại rồi chuyển thư chết. */
    LlmReply reply(ChatRequest request);

    /**
     * Như {@link #reply} nhưng báo chữ về TỪNG ĐOẠN ngay khi mô hình sinh ra ({@code onText}, theo đúng thứ tự, gọi ở luồng của người gọi) để lời đáp tới tai người học sớm hơn
     * (câu đầu không phải chờ cả lời đáp). Trả {@link LlmReply} đầy đủ ở cuối ({@code ttftMs} là thời gian tới đoạn chữ đầu). {@code onText} ném lỗi thì dừng đọc luồng ngay và lỗi
     * đó được ném lại nguyên vẹn (người gọi dùng để hủy khi người học ngắt). Mặc định (nhà cung cấp không hỗ trợ truyền luồng, bản giả): chờ trọn lời đáp rồi báo MỘT đoạn.
     * Ném lỗi (RuntimeException) khi mô hình lỗi; lỗi xảy ra SAU khi đã báo chữ thì người gọi không được thử lại cả việc (sẽ phát trùng).
     */
    default LlmReply replyStream(ChatRequest request, java.util.function.Consumer<String> onText) {
        LlmReply reply = reply(request);
        onText.accept(reply.text());
        return reply;
    }

    /**
     * Nhờ AI nhận xét cả buổi đã kết thúc: trả chuỗi JSON thô (xem {@link AssessReply}). Điểm KHÔNG do AI quyết định: AI chỉ cho một chỉ số thành phần
     * và vài dòng nhận xét; công thức chấm nằm ở {@code ScoreCalculator}. Ném lỗi (RuntimeException) khi mô hình lỗi hoặc quá hạn; worker thử lại.
     */
    AssessReply assess(AssessRequest request);

    /**
     * Nhờ AI kiểm tra lỗi ngữ pháp của MỘT câu người học: trả chuỗi JSON thô theo mẫu của {@link CorrectionReply}. Chạy ở worker ai.correction song song với việc gia sư đáp.
     * Ném lỗi (RuntimeException) khi mô hình lỗi hoặc quá hạn; worker thử lại.
     */
    CorrectionReply correct(CorrectionRequest request);

    /**
     * Nhờ AI gợi ý vài câu người học có thể nói tiếp ({@code hint.v1}): trả chuỗi JSON thô theo mẫu của {@link SuggestReply}. Người học đang chờ nên đây là việc ưu tiên cao;
     * ném lỗi (RuntimeException) khi mô hình lỗi, và người gọi rơi về mẫu câu của kịch bản.
     */
    SuggestReply suggest(SuggestRequest request);

    /**
     * Nhờ AI gộp bộ nhớ gia sư với nhận xét của buổi vừa xong ({@code memory.v1}): trả chuỗi JSON thô theo mẫu của {@link MemoryReply}. Chạy nền ở worker ai.memory.
     * Ném lỗi (RuntimeException) khi mô hình lỗi hoặc quá hạn; worker thử lại.
     */
    MemoryReply memorize(MemoryRequest request);
}
