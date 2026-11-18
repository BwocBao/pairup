package com.pairup.ai.llm;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * LLM GIẢ: trả một câu cố định, không gọi mạng. Dùng để dựng và thử hạ tầng hàng đợi, worker, ghi dữ liệu khi chưa chọn nhà cung cấp LLM.
 * Bật bằng pairup.ai.llm.mode=fake (mặc định hiện tại). Khi nối LLM thật, thêm bản cài đặt khác của {@link LlmClient} cho mode khác
 * và đổi mặc định; KHÔNG để mode=fake khi chạy thật với người dùng.
 */
@Component
@ConditionalOnProperty(name = "pairup.ai.llm.mode", havingValue = "fake", matchIfMissing = true)
public class FakeLlmClient implements LlmClient {

    @Override
    public LlmReply reply(ChatRequest request) {
        String text = "(Bản thử, chưa có AI thật) I heard you say: " + request.learnerText();
        return new LlmReply(text, "FAKE", "fake-echo", 1, 1, 0, 0, "fake-1");
    }

    /** Nhận xét giả cố định (điểm từ vựng 70, một gợi ý chung) theo cấu trúc feedback.v1. Chỉ để hạ tầng chạy được khi chưa có AI thật. */
    @Override
    public AssessReply assess(AssessRequest request) {
        String json = "{\"vocab_score\":70,\"vocab_comment_vi\":\"\",\"new_words\":[],\"strengths_vi\":[],\"recurring_errors\":[],"
                + "\"suggestion_vi\":\"(Bản thử, chưa có AI thật) Hãy luyện thêm để có nhận xét chi tiết.\"}";
        return new AssessReply(json, "FAKE", "fake-assess", "fake-1");
    }

    /** Gợi ý giả cố định. Chỉ để hạ tầng chạy được khi chưa có AI thật. */
    @Override
    public SuggestReply suggest(SuggestRequest request) {
        String json = "{\"suggestions\":[{\"text\":\"Yes, please.\",\"note_vi\":\"Đồng ý\"},{\"text\":\"Could you tell me more?\",\"note_vi\":\"Hỏi thêm\"},"
                + "{\"text\":\"Sorry, could you say that again?\",\"note_vi\":\"Nhờ nói lại\"}]}";
        return new SuggestReply(json, "FAKE", "fake-suggest", "fake-1");
    }

    /** Bộ nhớ giả: ghi nhận đã gặp buổi này, không có gì khác. Chỉ để hạ tầng chạy được khi chưa có AI thật. */
    @Override
    public MemoryReply memorize(MemoryRequest request) {
        String json = "{\"summary\":\"(Bản thử, chưa có AI thật) The learner is practising.\",\"frequent_errors\":[],\"vocab_to_review\":[],\"interests\":[]}";
        return new MemoryReply(json, "FAKE", "fake-memory", "fake-1");
    }

    /** Thẻ sửa lỗi giả: luôn "không có lỗi". Chỉ để hạ tầng chạy được khi chưa có AI thật. */
    @Override
    public CorrectionReply correct(CorrectionRequest request) {
        String json = "{\"has_error\":false,\"error_count\":0,\"error_type\":null,\"corrected\":null,\"explanation_vi\":null,\"confidence\":0.9}";
        return new CorrectionReply(json, "FAKE", "fake-correct", "fake-1");
    }
}
