package com.example.pairup.match;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.RtcCredentials;

/**
 * Trạng thái LUYỆN VỚI NGƯỜI trên máy này, từ lúc bấm "Tìm bạn luyện" đến lúc xem xong màn kết thúc buổi.
 *
 * <p>Là lớp dữ liệu thuần (không phụ thuộc Android) để kiểm thử bằng JUnit. {@link MatchController} giữ MỘT bản và mỗi lần đổi thì phát ra một bản SAO ({@link #copy()}) cho giao diện,
 * nên giao diện không thể sửa nhầm trạng thái gốc. Quy tắc chuyển trạng thái khi nhận sự kiện từ server nằm ở {@link MatchSignals}.</p>
 *
 * <ul>
 *   <li>{@code IDLE}: không tìm, không trong buổi nào.</li>
 *   <li>{@code SEARCHING}: đã vào hàng đợi, chờ server ghép ({@link #waitingSinceMillis}).</li>
 *   <li>{@code MATCHED}: đang trong một buổi (vào phòng Agora, đồng hồ tính từ {@link #startedAtMillis}).</li>
 *   <li>{@code ENDED}: buổi vừa kết thúc, giữ lại để màn kết thúc hiện lý do, thời lượng và các nút (lưu bạn, nhắn tin, đánh giá...). Được phép bắt đầu tìm mới ngay cả khi còn ở trạng thái này.</li>
 * </ul>
 */
public final class MatchState {

    public enum Phase { IDLE, SEARCHING, MATCHED, ENDED }

    /**
     * Vì sao buổi kết thúc: SELF = mình bấm kết thúc (hoặc máy khác của mình), PEER = người kia bấm kết thúc, PEER_NEXT = người kia bấm Next để sang người khác,
     * DISCONNECT = một bên mất kết nối quá lâu, BANNED = một bên bị khóa, ERROR = lỗi của app (không vào được phòng...), NONE = chưa kết thúc.
     */
    public enum EndReason { NONE, SELF, PEER, PEER_NEXT, DISCONNECT, BANNED, ERROR }

    @NonNull
    public Phase phase = Phase.IDLE;
    @NonNull
    public EndReason endReason = EndReason.NONE;
    /** Lời báo cho người dùng khi {@link EndReason#ERROR}. */
    @Nullable
    public String errorMessage;

    /** Lúc vào hàng đợi (mili giây), để đếm "đã chờ ... giây"; 0 nếu chưa biết. */
    public long waitingSinceMillis;

    /** Mã buổi; rỗng khi chưa ghép được. */
    @NonNull
    public String sessionId = "";
    /** Chủ đề chung của hai người; null nếu không có chủ đề chung. */
    @Nullable
    public String topic;
    public long peerId;
    @NonNull
    public String peerName = "";
    @Nullable
    public String peerAvatar;
    /** Cuộc trò chuyện riêng của hai người, có ngay khi ghép xong: chat trong lúc gọi và sau buổi đều dùng nó. */
    public long conversationId;
    /** Lúc buổi bắt đầu (mili giây); 0 nếu chưa. */
    public long startedAtMillis;
    /** Thông tin vào phòng Agora; có từ khi {@link Phase#MATCHED}. */
    @Nullable
    public RtcCredentials credentials;

    public boolean micOn = true;
    public boolean cameraOn = true;
    /** Người kia đã vào phòng Agora (nhìn thấy, nghe thấy được). */
    public boolean remoteJoined;
    /** Mic, camera của NGƯỜI KIA theo lời họ báo qua server: true bật, false tắt, null chưa báo (giao diện coi như đang bật). */
    @Nullable
    public Boolean peerMic;
    @Nullable
    public Boolean peerCamera;
    /** Server báo người kia mất kết nối WebSocket (khoảng 30 giây không quay lại thì buổi kết thúc). */
    public boolean peerDisconnected;

    /** Thời lượng buổi (giây) khi {@link Phase#ENDED}; -1 nếu chưa biết. */
    public int durationSeconds = -1;

    public boolean isPeerMicOff() {
        return Boolean.FALSE.equals(peerMic);
    }

    public boolean isPeerCameraOff() {
        return Boolean.FALSE.equals(peerCamera);
    }

    /** Đang tìm hoặc đang trong buổi. */
    public boolean isActive() {
        return phase == Phase.SEARCHING || phase == Phase.MATCHED;
    }

    /** Có thể bắt đầu tìm mới (chưa có gì, hoặc buổi trước đã xong). */
    public boolean isFree() {
        return phase == Phase.IDLE || phase == Phase.ENDED;
    }

    /** Vào hàng đợi, xóa sạch dữ liệu của buổi trước. */
    public void startSearching(long sinceMillis) {
        clearSession();
        this.phase = Phase.SEARCHING;
        this.endReason = EndReason.NONE;
        this.errorMessage = null;
        this.waitingSinceMillis = sinceMillis;
        this.durationSeconds = -1;
    }

    /** Về trạng thái rảnh (hủy tìm, hết hàng đợi, đăng xuất). */
    public void toIdle() {
        clearSession();
        this.phase = Phase.IDLE;
        this.endReason = EndReason.NONE;
        this.errorMessage = null;
        this.waitingSinceMillis = 0;
        this.durationSeconds = -1;
    }

    /** Buổi kết thúc: giữ lại thông tin người kia và cuộc trò chuyện cho màn kết thúc, bỏ thông tin phòng Agora. */
    public void end(@NonNull EndReason reason, @Nullable String message) {
        this.phase = Phase.ENDED;
        this.endReason = reason;
        this.errorMessage = message;
        this.credentials = null;
        this.remoteJoined = false;
        this.peerMic = null;
        this.peerCamera = null;
        this.peerDisconnected = false;
        this.waitingSinceMillis = 0;
    }

    private void clearSession() {
        this.sessionId = "";
        this.topic = null;
        this.peerId = 0;
        this.peerName = "";
        this.peerAvatar = null;
        this.conversationId = 0;
        this.startedAtMillis = 0;
        this.credentials = null;
        this.micOn = true;
        this.cameraOn = true;
        this.remoteJoined = false;
        this.peerMic = null;
        this.peerCamera = null;
        this.peerDisconnected = false;
    }

    @NonNull
    public MatchState copy() {
        MatchState c = new MatchState();
        c.phase = phase;
        c.endReason = endReason;
        c.errorMessage = errorMessage;
        c.waitingSinceMillis = waitingSinceMillis;
        c.sessionId = sessionId;
        c.topic = topic;
        c.peerId = peerId;
        c.peerName = peerName;
        c.peerAvatar = peerAvatar;
        c.conversationId = conversationId;
        c.startedAtMillis = startedAtMillis;
        c.credentials = credentials;
        c.micOn = micOn;
        c.cameraOn = cameraOn;
        c.remoteJoined = remoteJoined;
        c.peerMic = peerMic;
        c.peerCamera = peerCamera;
        c.peerDisconnected = peerDisconnected;
        c.durationSeconds = durationSeconds;
        return c;
    }
}
