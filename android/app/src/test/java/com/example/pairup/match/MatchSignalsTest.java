package com.example.pairup.match;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.MatchSessionInfo;
import com.example.pairup.network.ApiModels.MatchStateInfo;
import com.example.pairup.network.ApiModels.Peer;
import com.example.pairup.network.ApiModels.RtcCredentials;
import com.example.pairup.network.ApiModels.SessionSignal;
import org.junit.Test;

/**
 * Quy tắc cập nhật trạng thái "Luyện với người" khi nhận tin từ server: ghép được, kết quả API (WAITING, MATCHED, IDLE), sự kiện của buổi (người kia rớt mạng, đổi mic, kết thúc).
 * Trọng tâm: tin đến hai lần hoặc sai thứ tự không làm hỏng trạng thái.
 */
public class MatchSignalsTest {

    private static final long NOW = 1_700_000_000_000L;

    private static MatchSessionInfo session(String id) {
        MatchSessionInfo s = new MatchSessionInfo();
        s.sessionId = id;
        s.status = "ACTIVE";
        s.topic = "TRAVEL";
        s.conversationId = 42L;
        s.startedAt = "2023-11-14T22:13:20Z";
        s.peer = new Peer();
        s.peer.id = 7;
        s.peer.displayName = "Linh";
        s.peer.avatarUrl = "https://example.com/a.jpg";
        s.agora = new RtcCredentials();
        s.agora.appId = "app";
        s.agora.channel = "pu123";
        s.agora.uid = 5;
        s.agora.token = "tok";
        return s;
    }

    private static MatchStateInfo info(String status, MatchSessionInfo s) {
        MatchStateInfo i = new MatchStateInfo();
        i.status = status;
        i.session = s;
        return i;
    }

    private static SessionSignal signal(String type, String sessionId) {
        SessionSignal e = new SessionSignal();
        e.type = type;
        e.sessionId = sessionId;
        return e;
    }

    private static MatchState matched(String id) {
        MatchState s = new MatchState();
        assertTrue(MatchSignals.applyFound(s, session(id), NOW));
        return s;
    }

    // ------------------------------------------------------------------ ghép được

    @Test
    public void foundWhileSearchingEntersTheRoomWithAllDetails() {
        MatchState s = new MatchState();
        s.startSearching(NOW - 5_000);

        assertTrue(MatchSignals.applyFound(s, session("s1"), NOW));

        assertEquals(MatchState.Phase.MATCHED, s.phase);
        assertEquals("s1", s.sessionId);
        assertEquals("TRAVEL", s.topic);
        assertEquals(7, s.peerId);
        assertEquals("Linh", s.peerName);
        assertEquals("https://example.com/a.jpg", s.peerAvatar);
        assertEquals(42, s.conversationId);
        assertEquals("pu123", s.credentials.channel);
        assertEquals(1_700_000_000_000L, s.startedAtMillis);
        assertEquals(0, s.waitingSinceMillis);
        assertTrue(s.micOn && s.cameraOn);
        assertFalse(s.remoteJoined);
    }

    @Test
    public void foundTwiceIsIgnored() {
        MatchState s = matched("s1");
        assertFalse("cùng mã (sự kiện và kết quả API đến cùng lúc)", MatchSignals.applyFound(s, session("s1"), NOW));
        assertFalse("đang trong buổi thì không nhận buổi thứ hai", MatchSignals.applyFound(s, session("s2"), NOW));
        assertEquals("s1", s.sessionId);
    }

    @Test
    public void foundIsAcceptedWhenIdleOrJustEnded() {
        // đã hủy tìm nhưng đúng lúc đó server ghép được: vẫn phải vào phòng
        MatchState idle = new MatchState();
        assertTrue(MatchSignals.applyFound(idle, session("s1"), NOW));
        assertEquals(MatchState.Phase.MATCHED, idle.phase);

        MatchState ended = matched("s1");
        ended.end(MatchState.EndReason.SELF, null);
        assertTrue(MatchSignals.applyFound(ended, session("s2"), NOW));
        assertEquals("s2", ended.sessionId);
        assertEquals(MatchState.EndReason.NONE, ended.endReason);
    }

    @Test
    public void foundWithoutRoomInfoOrForAnEndedSessionIsIgnored() {
        MatchState s = new MatchState();
        MatchSessionInfo noAgora = session("s1");
        noAgora.agora = null;
        assertFalse(MatchSignals.applyFound(s, noAgora, NOW));
        MatchSessionInfo noId = session("s1");
        noId.sessionId = null;
        assertFalse(MatchSignals.applyFound(s, noId, NOW));
        MatchSessionInfo endedInfo = session("s1");
        endedInfo.status = "ENDED";
        assertFalse(MatchSignals.applyFound(s, endedInfo, NOW));
        assertFalse(MatchSignals.applyFound(s, null, NOW));
        assertEquals(MatchState.Phase.IDLE, s.phase);
    }

    @Test
    public void missingStartedAtFallsBackToNow() {
        MatchState s = new MatchState();
        MatchSessionInfo i = session("s1");
        i.startedAt = null;
        MatchSignals.applyFound(s, i, NOW);
        assertEquals(NOW, s.startedAtMillis);
    }

    // ------------------------------------------------------------------ kết quả API

    @Test
    public void waitingResultStartsSearchingAndKeepsServerTime() {
        MatchState s = new MatchState();
        MatchStateInfo waiting = info("WAITING", null);
        waiting.waitingSince = "2023-11-14T22:13:20Z";

        assertTrue(MatchSignals.applyState(s, waiting, NOW));

        assertEquals(MatchState.Phase.SEARCHING, s.phase);
        assertEquals(1_700_000_000_000L, s.waitingSinceMillis);
        assertFalse("kết quả y hệt thì không đổi", MatchSignals.applyState(s, waiting, NOW));
    }

    @Test
    public void waitingResultNeverDowngradesAnActiveSession() {
        MatchState s = matched("s1");
        assertFalse(MatchSignals.applyState(s, info("WAITING", null), NOW));
        assertEquals(MatchState.Phase.MATCHED, s.phase);
    }

    @Test
    public void matchedResultEntersTheRoom() {
        MatchState s = new MatchState();
        s.startSearching(NOW);
        assertTrue(MatchSignals.applyState(s, info("MATCHED", session("s1")), NOW));
        assertEquals(MatchState.Phase.MATCHED, s.phase);
    }

    @Test
    public void idleResultWhileSearchingDropsBackToIdle() {
        // server đã rút mình khỏi hàng đợi (mất WebSocket quá 10 giây)
        MatchState s = new MatchState();
        s.startSearching(NOW);
        assertTrue(MatchSignals.applyState(s, info("IDLE", null), NOW));
        assertEquals(MatchState.Phase.IDLE, s.phase);
    }

    @Test
    public void idleResultWhileMatchedMeansTheSessionEndedAndWeMissedTheEvent() {
        MatchState s = matched("s1");
        assertTrue(MatchSignals.applyState(s, info("IDLE", null), NOW + 125_000));
        assertEquals(MatchState.Phase.ENDED, s.phase);
        assertEquals(MatchState.EndReason.PEER, s.endReason);
        assertEquals("giữ người kia và cuộc trò chuyện cho màn kết thúc", "Linh", s.peerName);
        assertEquals(42, s.conversationId);
        assertEquals("thời lượng tính tại chỗ", 125 - 0, s.durationSeconds);
    }

    @Test
    public void idleResultWhenAlreadyIdleChangesNothing() {
        assertFalse(MatchSignals.applyState(new MatchState(), info("IDLE", null), NOW));
        assertFalse(MatchSignals.applyState(new MatchState(), null, NOW));
        assertFalse(MatchSignals.applyState(new MatchState(), new MatchStateInfo(), NOW));
    }

    // ------------------------------------------------------------------ sự kiện của buổi

    @Test
    public void peerDisconnectAndReconnectToggleTheFlag() {
        MatchState s = matched("s1");
        assertTrue(MatchSignals.applySession(s, signal("PEER_DISCONNECTED", "s1"), NOW));
        assertTrue(s.peerDisconnected);
        assertFalse("lặp lại vô hại", MatchSignals.applySession(s, signal("PEER_DISCONNECTED", "s1"), NOW));
        assertTrue(MatchSignals.applySession(s, signal("PEER_RECONNECTED", "s1"), NOW));
        assertFalse(s.peerDisconnected);
        assertFalse(MatchSignals.applySession(s, signal("PEER_RECONNECTED", "s1"), NOW));
    }

    @Test
    public void peerMediaCarriesTheFullCurrentState() {
        MatchState s = matched("s1");
        SessionSignal e = signal("PEER_MEDIA", "s1");
        e.mic = false;
        e.camera = null;
        assertTrue(MatchSignals.applySession(s, e, NOW));
        assertTrue(s.isPeerMicOff());
        assertFalse(s.isPeerCameraOff());
        assertNull(s.peerCamera);
        assertFalse("trạng thái y hệt thì không đổi", MatchSignals.applySession(s, e, NOW));

        e.mic = true;
        e.camera = false;
        assertTrue(MatchSignals.applySession(s, e, NOW));
        assertFalse(s.isPeerMicOff());
        assertTrue(s.isPeerCameraOff());
    }

    @Test
    public void sessionEndedByThePeerEndsOurSessionWithDurationAndConversation() {
        MatchState s = matched("s1");
        SessionSignal e = signal("SESSION_ENDED", "s1");
        e.reason = "END";
        e.byPeer = true;
        e.durationSeconds = 300;
        e.conversationId = 99L;

        assertTrue(MatchSignals.applySession(s, e, NOW));

        assertEquals(MatchState.Phase.ENDED, s.phase);
        assertEquals(MatchState.EndReason.PEER, s.endReason);
        assertEquals(300, s.durationSeconds);
        assertEquals(99, s.conversationId);
        assertNull(s.credentials);
        assertEquals("Linh", s.peerName);
    }

    @Test
    public void endReasonsAreSeenFromOurSide() {
        assertEquals(MatchState.EndReason.PEER, MatchSignals.endReasonOf("END", true));
        assertEquals(MatchState.EndReason.SELF, MatchSignals.endReasonOf("END", false));
        assertEquals(MatchState.EndReason.PEER_NEXT, MatchSignals.endReasonOf("NEXT", true));
        assertEquals(MatchState.EndReason.SELF, MatchSignals.endReasonOf("NEXT", false));
        assertEquals(MatchState.EndReason.DISCONNECT, MatchSignals.endReasonOf("DISCONNECT", true));
        assertEquals(MatchState.EndReason.DISCONNECT, MatchSignals.endReasonOf("DISCONNECT", false));
        assertEquals(MatchState.EndReason.BANNED, MatchSignals.endReasonOf("BANNED", false));
        assertEquals(MatchState.EndReason.SELF, MatchSignals.endReasonOf(null, false));
    }

    @Test
    public void eventsOfAnotherSessionOrPhaseAreIgnored() {
        MatchState s = matched("s1");
        // buổi cũ (đã bấm Next) vừa gửi SESSION_ENDED muộn: không được kéo buổi mới xuống
        assertFalse(MatchSignals.applySession(s, signal("SESSION_ENDED", "old-session"), NOW));
        assertFalse(MatchSignals.applySession(s, signal("PEER_DISCONNECTED", "old-session"), NOW));
        assertEquals(MatchState.Phase.MATCHED, s.phase);
        assertEquals("s1", s.sessionId);

        MatchState searching = new MatchState();
        searching.startSearching(NOW);
        assertFalse(MatchSignals.applySession(searching, signal("SESSION_ENDED", "s1"), NOW));

        assertFalse(MatchSignals.applySession(s, signal("SOMETHING_NEW", "s1"), NOW));
        assertFalse(MatchSignals.applySession(s, null, NOW));
        assertFalse(MatchSignals.applySession(s, new SessionSignal(), NOW));
    }

    @Test
    public void sessionEndedWithoutDurationFallsBackToTimeSinceStart() {
        MatchState s = matched("s1");
        SessionSignal e = signal("SESSION_ENDED", "s1");
        e.reason = "DISCONNECT";
        MatchSignals.applySession(s, e, NOW + 61_000);
        assertEquals(61, s.durationSeconds);
        assertEquals(MatchState.EndReason.DISCONNECT, s.endReason);
    }

    // ------------------------------------------------------------------ vòng đời đầy đủ

    @Test
    public void nextThenFoundAgainStartsAFreshSession() {
        MatchState s = matched("s1");
        s.peerMic = false;
        s.peerDisconnected = true;
        s.startSearching(NOW + 1_000);                         // bấm Next
        assertEquals("", s.sessionId);
        assertEquals("", s.peerName);
        assertNull(s.peerMic);
        assertFalse(s.peerDisconnected);

        assertTrue(MatchSignals.applyFound(s, session("s2"), NOW + 5_000));
        assertEquals("s2", s.sessionId);
        assertFalse(s.peerDisconnected);
        assertTrue(s.micOn && s.cameraOn);
    }

    @Test
    public void copyIsIndependentOfTheOriginal() {
        MatchState s = matched("s1");
        MatchState copy = s.copy();
        s.peerName = "Khác";
        s.micOn = false;
        assertEquals("Linh", copy.peerName);
        assertTrue(copy.micOn);
        assertEquals("s1", copy.sessionId);
    }
}
