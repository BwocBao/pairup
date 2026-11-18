package com.example.pairup.data;

import androidx.annotation.Nullable;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.AiFeedback;
import com.example.pairup.network.ApiModels.AiMemory;
import com.example.pairup.network.ApiModels.AiScenario;
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiSessionDetail;
import com.example.pairup.network.ApiModels.AiSessionPage;
import com.example.pairup.network.ApiModels.ResumeAiSessionRequest;
import com.example.pairup.network.ApiModels.StartAiSessionRequest;
import com.example.pairup.network.ApiModels.StartedAiSession;
import com.example.pairup.network.PairUpApi;

import java.util.List;

/**
 * Tầng dữ liệu cho GIA SƯ AI (phần gọi API thường: chủ đề, bắt đầu/tiếp tục/kết thúc buổi, nhận xét, lịch sử, bộ nhớ). Phần hội thoại thời gian thực
 * (nói, lời đáp từng câu, sửa lỗi, gợi ý) đi qua WebSocket, xem {@link ChatRealtime}. Cùng quy ước với {@link ProgressRepository}: gọi bất đồng bộ,
 * kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt (mã lỗi ổn định ở {@code onError(code, message)}).
 */
public final class AiRepository {

    private final PairUpApi api;

    public AiRepository() {
        this.api = ApiClient.get().api();
    }

    /** Chủ đề gợi ý cho "Chủ đề dành cho bạn" (tối đa 10). */
    public void recommendedScenarios(AuthRepository.Callback<List<AiScenario>> callback) {
        api.aiRecommendedScenarios().enqueue(new ResultCallback<>(callback, false));
    }

    public void searchScenarios(@Nullable String query, @Nullable String level, AuthRepository.Callback<List<AiScenario>> callback) {
        api.aiScenarios(query, level).enqueue(new ResultCallback<>(callback, false));
    }

    /** Bắt đầu buổi. {@code correctionMode}: IMMEDIATE (sửa ngay từng câu) hoặc END. */
    public void start(String scenarioId, String correctionMode, AuthRepository.Callback<StartedAiSession> callback) {
        api.aiStartSession(new StartAiSessionRequest(scenarioId, correctionMode)).enqueue(new ResultCallback<>(callback, false));
    }

    /** Tiếp tục buổi cũ (buổi mới nối tiếp). {@code correctionMode} null = giữ cách sửa lỗi của buổi cũ. */
    public void resume(String sessionId, @Nullable String correctionMode, AuthRepository.Callback<StartedAiSession> callback) {
        api.aiResumeSession(sessionId, new ResumeAiSessionRequest(correctionMode)).enqueue(new ResultCallback<>(callback, false));
    }

    public void end(String sessionId, AuthRepository.Callback<AiSession> callback) {
        api.aiEndSession(sessionId).enqueue(new ResultCallback<>(callback, false));
    }

    public void feedback(String sessionId, AuthRepository.Callback<AiFeedback> callback) {
        api.aiFeedback(sessionId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Một trang lịch sử, mới nhất trước. */
    public void sessions(@Nullable String before, int limit, AuthRepository.Callback<AiSessionPage> callback) {
        api.aiSessions(before, limit).enqueue(new ResultCallback<>(callback, false));
    }

    public void sessionDetail(String sessionId, AuthRepository.Callback<AiSessionDetail> callback) {
        api.aiSessionDetail(sessionId).enqueue(new ResultCallback<>(callback, false));
    }

    public void deleteSession(String sessionId, AuthRepository.Callback<Void> callback) {
        api.aiDeleteSession(sessionId).enqueue(new ResultCallback<>(callback, true));
    }

    public void memory(AuthRepository.Callback<AiMemory> callback) {
        api.aiMemory().enqueue(new ResultCallback<>(callback, false));
    }

    public void deleteMemory(AuthRepository.Callback<Void> callback) {
        api.aiDeleteMemory().enqueue(new ResultCallback<>(callback, true));
    }
}
