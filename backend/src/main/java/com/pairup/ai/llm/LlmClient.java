package com.pairup.ai.llm;

/**
 * Cổng gọi mô hình ngôn ngữ (LLM) của gia sư AI. Worker chỉ biết giao diện này, nên đổi nhà cung cấp (API miễn phí, Ollama) hay dùng bản giả
 * khi thử đều không phải sửa worker. Hiện chỉ có {@link FakeLlmClient}; bản thật làm ở bước nối LLM.
 */
public interface LlmClient {

    /** Sinh lời đáp của gia sư cho một lượt nói. Ném lỗi (RuntimeException) khi mô hình lỗi hoặc quá hạn; worker sẽ thử lại rồi chuyển thư chết. */
    LlmReply reply(ChatRequest request);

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
}
