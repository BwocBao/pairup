package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels;
import com.example.pairup.network.ApiModels.MatchPreferences;
import com.example.pairup.network.ApiModels.MatchStateInfo;
import com.example.pairup.network.ApiModels.MatchTopic;
import com.example.pairup.network.ApiModels.SessionSummary;
import com.example.pairup.network.ApiModels.UpdateMatchPreferencesRequest;
import com.example.pairup.network.PairUpApi;
import java.util.List;

/**
 * Tầng dữ liệu cho LUYỆN VỚI NGƯỜI (ghép cặp ngẫu nhiên): các lời gọi API tìm, hủy, Next, kết thúc, đánh giá, bộ lọc. Sự kiện bất đồng bộ (đã tìm được người, người kia rớt mạng,
 * buổi kết thúc) đi qua WebSocket ({@link ChatRealtime}); hình và tiếng đi qua Agora, không qua đây.
 *
 * <p>Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt. Các API trả 204 (không nội dung) phải tạo
 * {@link ResultCallback} với {@code allowEmptyBody = true}, nếu không mọi lần thành công bị tính là lỗi.</p>
 */
public final class MatchRepository {

    private final PairUpApi api;

    public MatchRepository() {
        this.api = ApiClient.get().api();
    }

    /** Bấm tìm bạn luyện: MATCHED (vào phòng ngay) hoặc WAITING (chờ sự kiện MATCH_FOUND). */
    public void join(AuthRepository.Callback<MatchStateInfo> callback) {
        api.matchJoin().enqueue(new ResultCallback<>(callback, false));
    }

    /** Hủy tìm. Trả MATCHED nếu đúng lúc đó đã được ghép: phải vào phòng, không bỏ qua. */
    public void leave(AuthRepository.Callback<MatchStateInfo> callback) {
        api.matchLeave().enqueue(new ResultCallback<>(callback, false));
    }

    /** Hỏi lại mình đang rảnh, đang chờ hay đang trong buổi (và xin token Agora mới). */
    public void current(AuthRepository.Callback<MatchStateInfo> callback) {
        api.matchCurrent().enqueue(new ResultCallback<>(callback, false));
    }

    public void next(String sessionId, AuthRepository.Callback<MatchStateInfo> callback) {
        api.matchNext(sessionId).enqueue(new ResultCallback<>(callback, false));
    }

    public void end(String sessionId, AuthRepository.Callback<SessionSummary> callback) {
        api.matchEnd(sessionId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Báo mic, camera của mình (truyền null cho trường không đổi, phải có ít nhất một). Người kia hiện "đã tắt mic, camera". */
    public void mediaStatus(String sessionId, Boolean mic, Boolean camera, AuthRepository.Callback<Void> callback) {
        api.matchMediaStatus(sessionId, new ApiModels.MediaStatusRequest(mic, camera)).enqueue(new ResultCallback<>(callback, true));
    }

    /** Thích (1) hoặc không thích (-1) buổi vừa kết thúc. */
    public void rate(String sessionId, int rating, AuthRepository.Callback<Void> callback) {
        api.matchRate(sessionId, new ApiModels.RatingRequest(rating)).enqueue(new ResultCallback<>(callback, true));
    }

    /** Các chủ đề đang hiện (admin quản lý), theo thứ tự hiển thị. */
    public void topics(AuthRepository.Callback<List<MatchTopic>> callback) {
        api.topics().enqueue(new ResultCallback<>(callback, false));
    }

    public void preferences(AuthRepository.Callback<MatchPreferences> callback) {
        api.matchPreferences().enqueue(new ResultCallback<>(callback, false));
    }

    /** Lưu bộ lọc (trình độ chấp nhận và chủ đề). Ít nhất một cờ trình độ phải bật, tối đa 5 chủ đề. */
    public void updatePreferences(boolean same, boolean lower, boolean higher, List<String> topics, AuthRepository.Callback<MatchPreferences> callback) {
        api.updateMatchPreferences(new UpdateMatchPreferencesRequest(same, lower, higher, topics)).enqueue(new ResultCallback<>(callback, false));
    }
}
