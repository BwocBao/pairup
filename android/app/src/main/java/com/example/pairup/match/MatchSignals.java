package com.example.pairup.match;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.MatchSessionInfo;
import com.example.pairup.network.ApiModels.MatchStateInfo;
import com.example.pairup.network.ApiModels.SessionSignal;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * Quy tắc cập nhật {@link MatchState} khi nhận tin từ server (sự kiện WebSocket hoặc kết quả API). Hàm thuần (không dùng Android) nên kiểm thử được trên JVM; {@link MatchController}
 * chỉ lo việc phụ khi giai đoạn đổi (vào hoặc rời phòng Agora, dịch vụ nền).
 *
 * <p>Mỗi hàm trả {@code true} nếu trạng thái ĐÃ ĐỔI. Ba nguyên tắc chống lỗi do tin đến sai thứ tự hoặc đến hai lần (cùng một thông tin có thể tới bằng nhiều đường: kết quả
 * {@code POST /api/match/join}, sự kiện MATCH_FOUND, và {@code GET /api/match/current}):</p>
 * <ul>
 *   <li>Chống trùng theo mã buổi: buổi đang diễn ra mà nhận lại đúng mã đó thì bỏ qua.</li>
 *   <li>Sự kiện của buổi KHÁC (ví dụ buổi cũ vừa bấm Next, server gửi SESSION_ENDED muộn) bị bỏ qua, không được kéo trạng thái của buổi mới.</li>
 *   <li>Đang trong buổi thì không nhận MATCH_FOUND thứ hai (một người chỉ ở một buổi).</li>
 * </ul>
 */
public final class MatchSignals {

    private MatchSignals() {
    }

    /**
     * Server báo đã ghép được (sự kiện MATCH_FOUND, hoặc kết quả có {@code session}). Vào trạng thái MATCHED nếu đang tìm, đang rảnh hoặc vừa kết thúc buổi trước.
     * Thiếu mã buổi hoặc thiếu thông tin vào phòng thì bỏ qua (không vào được phòng thì không có gì để hiện).
     */
    public static boolean applyFound(@NonNull MatchState state, @Nullable MatchSessionInfo info, long now) {
        if (info == null || info.sessionId == null || info.agora == null || "ENDED".equals(info.status)) {
            return false;
        }
        if (state.phase == MatchState.Phase.MATCHED) {
            return false;
        }
        state.phase = MatchState.Phase.MATCHED;
        state.endReason = MatchState.EndReason.NONE;
        state.errorMessage = null;
        state.waitingSinceMillis = 0;
        state.durationSeconds = -1;
        state.sessionId = info.sessionId;
        state.topic = info.topic;
        state.peerId = info.peer == null ? 0 : info.peer.id;
        state.peerName = info.peer == null || info.peer.displayName == null ? "" : info.peer.displayName;
        state.peerAvatar = info.peer == null ? null : info.peer.avatarUrl;
        state.conversationId = info.conversationId == null ? 0 : info.conversationId;
        long started = parseMillis(info.startedAt);
        state.startedAtMillis = started > 0 ? started : now;
        state.credentials = info.agora;
        state.micOn = true;
        state.cameraOn = true;
        state.remoteJoined = false;
        state.peerMic = info.peerMic;
        state.peerCamera = info.peerCamera;
        state.peerDisconnected = false;
        return true;
    }

    /**
     * Kết quả của {@code POST /api/match/join, leave, next} hoặc {@code GET /api/match/current}: WAITING (đang chờ), MATCHED (đang trong buổi), IDLE (rảnh).
     * Dùng cả để KHÔI PHỤC khi mở lại app hoặc nối lại mạng: máy nghĩ một đằng, server nói một nẻo thì theo server.
     */
    public static boolean applyState(@NonNull MatchState state, @Nullable MatchStateInfo info, long now) {
        if (info == null || info.status == null) {
            return false;
        }
        switch (info.status) {
            case "MATCHED":
                return applyFound(state, info.session, now);
            case "WAITING": {
                long since = parseMillis(info.waitingSince);
                if (state.phase == MatchState.Phase.MATCHED) {
                    return false;
                }
                if (state.phase == MatchState.Phase.SEARCHING) {
                    if (since > 0 && since != state.waitingSinceMillis) {
                        state.waitingSinceMillis = since;
                        return true;
                    }
                    return false;
                }
                state.startSearching(since > 0 ? since : now);
                return true;
            }
            case "IDLE":
            default:
                if (state.phase == MatchState.Phase.SEARCHING) {
                    state.toIdle();
                    return true;
                }
                if (state.phase == MatchState.Phase.MATCHED) {
                    // Server không còn buổi nào của mình: buổi đã kết thúc mà mình lỡ sự kiện. Giữ người kia và cuộc trò chuyện cho màn kết thúc.
                    state.durationSeconds = secondsSince(state.startedAtMillis, now);
                    state.end(MatchState.EndReason.PEER, null);
                    return true;
                }
                return false;
        }
    }

    /**
     * Sự kiện ở {@code /user/queue/session}: người kia rớt mạng hoặc quay lại, đổi mic hoặc camera, hoặc buổi kết thúc. Chỉ nhận khi đang trong buổi và đúng mã buổi.
     */
    public static boolean applySession(@NonNull MatchState state, @Nullable SessionSignal event, long now) {
        if (event == null || event.type == null || state.phase != MatchState.Phase.MATCHED
                || event.sessionId == null || !event.sessionId.equals(state.sessionId)) {
            return false;
        }
        switch (event.type) {
            case "PEER_DISCONNECTED":
                if (state.peerDisconnected) {
                    return false;
                }
                state.peerDisconnected = true;
                return true;
            case "PEER_RECONNECTED":
                if (!state.peerDisconnected) {
                    return false;
                }
                state.peerDisconnected = false;
                return true;
            case "PEER_MEDIA": {
                boolean same = java.util.Objects.equals(state.peerMic, event.mic) && java.util.Objects.equals(state.peerCamera, event.camera);
                state.peerMic = event.mic;
                state.peerCamera = event.camera;
                return !same;
            }
            case "SESSION_ENDED":
                state.durationSeconds = event.durationSeconds != null ? event.durationSeconds : secondsSince(state.startedAtMillis, now);
                if (event.conversationId != null && event.conversationId > 0) {
                    state.conversationId = event.conversationId;
                }
                state.end(endReasonOf(event.reason, Boolean.TRUE.equals(event.byPeer)), null);
                return true;
            default:
                return false;
        }
    }

    /**
     * Lý do kết thúc theo mắt MÌNH: END hoặc NEXT do người kia thì là PEER hoặc PEER_NEXT; do chính mình (kể cả máy khác của mình) thì SELF; DISCONNECT và BANNED giữ nguyên.
     */
    @NonNull
    static MatchState.EndReason endReasonOf(@Nullable String reason, boolean byPeer) {
        if ("DISCONNECT".equals(reason)) {
            return MatchState.EndReason.DISCONNECT;
        }
        if ("BANNED".equals(reason)) {
            return MatchState.EndReason.BANNED;
        }
        if ("NEXT".equals(reason)) {
            return byPeer ? MatchState.EndReason.PEER_NEXT : MatchState.EndReason.SELF;
        }
        return byPeer ? MatchState.EndReason.PEER : MatchState.EndReason.SELF;
    }

    /** Thời gian ISO-8601 của server ("2026-11-11T08:00:00Z") ra mili giây; 0 nếu thiếu hoặc sai. */
    public static long parseMillis(@Nullable String iso) {
        if (iso == null || iso.isEmpty()) {
            return 0;
        }
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (DateTimeParseException e) {
            return 0;
        }
    }

    private static int secondsSince(long startedAtMillis, long now) {
        return startedAtMillis > 0 ? (int) Math.max(0, (now - startedAtMillis) / 1000) : 0;
    }
}
