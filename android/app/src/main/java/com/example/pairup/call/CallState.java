package com.example.pairup.call;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.RtcCredentials;

/**
 * Trạng thái của MỘT cuộc gọi video trên máy này, từ lúc bấm gọi (hoặc có người gọi tới) đến lúc kết thúc.
 *
 * <p>Là lớp dữ liệu thuần (không phụ thuộc Android) để kiểm thử được bằng JUnit. {@link CallController} giữ một bản và mỗi lần đổi thì phát ra một
 * bản SAO ({@link #copy()}) cho giao diện, nên giao diện không thể sửa nhầm trạng thái gốc.</p>
 *
 * <ul>
 *   <li>{@code IDLE}: không có cuộc gọi.</li>
 *   <li>{@code OUTGOING}: mình gọi, đang đổ chuông bên kia (tối đa 60 giây).</li>
 *   <li>{@code INCOMING}: có người gọi mình, đang đổ chuông trên máy này.</li>
 *   <li>{@code CONNECTED}: đã nhận, đang vào phòng / đang nói chuyện (chưa chắc người kia đã vào: xem {@link #remoteJoined}).</li>
 *   <li>{@code ENDED}: vừa kết thúc, giữ lại để màn hình hiện lý do ({@link #endReason}); cuộc gọi mới được phép bắt đầu ngay cả khi còn ở trạng thái này.</li>
 * </ul>
 */
public final class CallState {

    public enum Phase { IDLE, OUTGOING, INCOMING, CONNECTED, ENDED }

    /** Vì sao kết thúc: UNAVAILABLE = mình gọi mà người kia bận, từ chối hoặc không nghe; MISSED = có người gọi mà mình chưa kịp nhận; ENDED = kết thúc bình thường. */
    public enum EndReason { NONE, UNAVAILABLE, MISSED, ENDED, ERROR }

    @NonNull
    public Phase phase = Phase.IDLE;
    @NonNull
    public EndReason endReason = EndReason.NONE;
    /** Lời báo cho người dùng khi {@link EndReason#ERROR}. */
    @Nullable
    public String errorMessage;

    /** Mã cuộc gọi; rỗng khi mình vừa bấm gọi mà server chưa trả lời. */
    @NonNull
    public String callId = "";
    public long conversationId;
    public long peerId;
    @NonNull
    public String peerName = "";
    @Nullable
    public String peerAvatar;

    /** Lúc hết đổ chuông (mili giây); 0 nếu chưa biết. */
    public long expiresAtMillis;
    /** Lúc cuộc gọi được nhận (mili giây); 0 nếu chưa. Đồng hồ trong phòng tính từ đây. */
    public long acceptedAtMillis;
    /** Thông tin vào phòng Agora; có từ khi {@link Phase#CONNECTED}. */
    @Nullable
    public RtcCredentials credentials;

    public boolean micOn = true;
    public boolean cameraOn = true;
    /** Người kia đã vào phòng Agora (nhìn thấy / nghe thấy được). */
    public boolean remoteJoined;
    /** Mic, camera của NGƯỜI KIA theo lời họ báo qua server: true bật, false tắt, null chưa báo (giao diện coi như đang bật). */
    @Nullable
    public Boolean peerMic;
    @Nullable
    public Boolean peerCamera;

    public boolean isPeerMicOff() {
        return Boolean.FALSE.equals(peerMic);
    }

    public boolean isPeerCameraOff() {
        return Boolean.FALSE.equals(peerCamera);
    }

    /** Cuộc gọi còn đang diễn ra (đổ chuông hoặc đang nói chuyện). */
    public boolean isActive() {
        return phase == Phase.OUTGOING || phase == Phase.INCOMING || phase == Phase.CONNECTED;
    }

    /** Có thể bắt đầu hoặc nhận một cuộc gọi mới (chưa có gì, hoặc cuộc trước đã xong). */
    public boolean isFree() {
        return phase == Phase.IDLE || phase == Phase.ENDED;
    }

    /** Xóa sạch về trạng thái bắt đầu một cuộc gọi mới cho người {@code peer}. */
    public void begin(@NonNull Phase newPhase, @NonNull String callId, long conversationId, long peerId, @NonNull String peerName, @Nullable String peerAvatar,
                      long expiresAtMillis) {
        this.phase = newPhase;
        this.endReason = EndReason.NONE;
        this.errorMessage = null;
        this.callId = callId;
        this.conversationId = conversationId;
        this.peerId = peerId;
        this.peerName = peerName;
        this.peerAvatar = peerAvatar;
        this.expiresAtMillis = expiresAtMillis;
        this.acceptedAtMillis = 0;
        this.credentials = null;
        this.micOn = true;
        this.cameraOn = true;
        this.remoteJoined = false;
        this.peerMic = null;
        this.peerCamera = null;
    }

    /** Kết thúc cuộc gọi với lý do cho giao diện. */
    public void end(@NonNull EndReason reason, @Nullable String message) {
        this.phase = Phase.ENDED;
        this.endReason = reason;
        this.errorMessage = message;
        this.credentials = null;
        this.remoteJoined = false;
        this.peerMic = null;
        this.peerCamera = null;
    }

    @NonNull
    public CallState copy() {
        CallState c = new CallState();
        c.phase = phase;
        c.endReason = endReason;
        c.errorMessage = errorMessage;
        c.callId = callId;
        c.conversationId = conversationId;
        c.peerId = peerId;
        c.peerName = peerName;
        c.peerAvatar = peerAvatar;
        c.expiresAtMillis = expiresAtMillis;
        c.acceptedAtMillis = acceptedAtMillis;
        c.credentials = credentials;
        c.micOn = micOn;
        c.cameraOn = cameraOn;
        c.remoteJoined = remoteJoined;
        c.peerMic = peerMic;
        c.peerCamera = peerCamera;
        return c;
    }
}
