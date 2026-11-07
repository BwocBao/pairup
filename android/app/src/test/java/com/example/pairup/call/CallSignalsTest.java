package com.example.pairup.call;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.CallEvent;
import com.example.pairup.network.ApiModels.CallInfo;
import com.example.pairup.network.ApiModels.Peer;
import com.example.pairup.network.ApiModels.RtcCredentials;
import org.junit.Test;

/** Quy tắc chuyển giai đoạn của một cuộc gọi khi nhận sự kiện từ server: đúng người, đúng cuộc, không bị sự kiện muộn hay trùng làm hỏng. */
public class CallSignalsTest {

    private static final long NOW = 1_000_000L;

    private static CallEvent event(String type, String callId) {
        CallEvent e = new CallEvent();
        e.type = type;
        e.callId = callId;
        e.conversationId = 6;
        Peer peer = new Peer();
        peer.id = 9;
        peer.displayName = "Hana";
        peer.avatarUrl = "https://x/h.jpg";
        e.peer = peer;
        e.expiresAt = "2026-11-01T09:31:00Z";
        return e;
    }

    private static CallEvent accepted(String callId, boolean withAgora) {
        CallEvent e = event(CallSignals.ACCEPTED, callId);
        if (withAgora) {
            RtcCredentials c = new RtcCredentials();
            c.appId = "app";
            c.channel = "pu1";
            c.uid = 7;
            c.token = "tok";
            e.agora = c;
        }
        return e;
    }

    private static CallState outgoing(String callId) {
        CallState s = new CallState();
        s.begin(CallState.Phase.OUTGOING, callId, 6, 9, "Hana", null, NOW + 60_000);
        return s;
    }

    private static CallState incoming(String callId) {
        CallState s = new CallState();
        s.begin(CallState.Phase.INCOMING, callId, 6, 9, "Hana", null, NOW + 60_000);
        return s;
    }

    private static CallState connected(String callId) {
        CallState s = outgoing(callId);
        assertTrue(CallSignals.apply(s, accepted(callId, true), NOW));
        return s;
    }

    @Test
    public void inviteStartsRingingWithPeerDetails() {
        CallState s = new CallState();

        assertTrue(CallSignals.apply(s, event(CallSignals.INVITE, "c1"), NOW));

        assertEquals(CallState.Phase.INCOMING, s.phase);
        assertEquals("c1", s.callId);
        assertEquals(6, s.conversationId);
        assertEquals(9, s.peerId);
        assertEquals("Hana", s.peerName);
        assertEquals("https://x/h.jpg", s.peerAvatar);
        assertEquals(1793525460000L, s.expiresAtMillis);
    }

    @Test
    public void inviteIsIgnoredWhileAnotherCallIsActive() {
        for (CallState s : new CallState[]{outgoing("c1"), incoming("c1"), connected("c1")}) {
            CallState.Phase before = s.phase;
            assertFalse("INVITE trùng hoặc của cuộc khác không được đè", CallSignals.apply(s, event(CallSignals.INVITE, "c2"), NOW));
            assertFalse(CallSignals.apply(s, event(CallSignals.INVITE, "c1"), NOW));
            assertEquals(before, s.phase);
            assertEquals("c1", s.callId);
        }
    }

    @Test
    public void inviteIsAcceptedAfterAPreviousCallEnded() {
        CallState s = outgoing("old");
        s.end(CallState.EndReason.UNAVAILABLE, null);

        assertTrue(CallSignals.apply(s, event(CallSignals.INVITE, "new"), NOW));

        assertEquals(CallState.Phase.INCOMING, s.phase);
        assertEquals("new", s.callId);
        assertEquals("làm sạch lý do kết thúc của cuộc trước", CallState.EndReason.NONE, s.endReason);
    }

    @Test
    public void calleeAcceptingMakesCallerConnectedWithCredentials() {
        CallState s = outgoing("c1");

        assertTrue(CallSignals.apply(s, accepted("c1", true), NOW));

        assertEquals(CallState.Phase.CONNECTED, s.phase);
        assertEquals(NOW, s.acceptedAtMillis);
        assertNotNull(s.credentials);
        assertEquals("pu1", s.credentials.channel);
        assertEquals(7, s.credentials.uid);
    }

    @Test
    public void acceptedWithoutCredentialsDoesNotConnectCaller() {
        CallState s = outgoing("c1");

        assertFalse(CallSignals.apply(s, accepted("c1", false), NOW));
        assertEquals(CallState.Phase.OUTGOING, s.phase);
        assertNull(s.credentials);
    }

    @Test
    public void acceptedOnAnotherDeviceSilencesThisPhone() {
        CallState s = incoming("c1");

        assertTrue("ACCEPTED không có agora ở bên người được gọi = máy khác đã nhận", CallSignals.apply(s, accepted("c1", false), NOW));

        assertEquals(CallState.Phase.ENDED, s.phase);
    }

    @Test
    public void unavailableWhenCalleeRejectsOrDoesNotAnswer() {
        for (String type : new String[]{CallSignals.REJECTED, CallSignals.EXPIRED}) {
            CallState s = outgoing("c1");
            assertTrue(CallSignals.apply(s, event(type, "c1"), NOW));
            assertEquals(CallState.Phase.ENDED, s.phase);
            assertEquals(type, CallState.EndReason.UNAVAILABLE, s.endReason);
        }
    }

    @Test
    public void missedWhenCallerCancelsOrRingingExpires() {
        for (String type : new String[]{CallSignals.CANCELLED, CallSignals.EXPIRED}) {
            CallState s = incoming("c1");
            assertTrue(CallSignals.apply(s, event(type, "c1"), NOW));
            assertEquals(CallState.Phase.ENDED, s.phase);
            assertEquals(type, CallState.EndReason.MISSED, s.endReason);
        }
    }

    @Test
    public void endedClosesAConnectedCallNormally() {
        CallState s = connected("c1");

        assertTrue(CallSignals.apply(s, event(CallSignals.ENDED, "c1"), NOW));

        assertEquals(CallState.Phase.ENDED, s.phase);
        assertEquals(CallState.EndReason.ENDED, s.endReason);
        assertNull("rời phòng thì bỏ thông tin vào phòng", s.credentials);
        assertFalse(s.remoteJoined);
    }

    @Test
    public void eventsOfAnotherCallOrWhenIdleAreIgnored() {
        CallState connected = connected("c1");
        assertFalse(CallSignals.apply(connected, event(CallSignals.ENDED, "other"), NOW));
        assertEquals(CallState.Phase.CONNECTED, connected.phase);

        CallState idle = new CallState();
        assertFalse(CallSignals.apply(idle, event(CallSignals.ENDED, "c1"), NOW));
        assertFalse(CallSignals.apply(idle, accepted("c1", true), NOW));
        assertEquals(CallState.Phase.IDLE, idle.phase);

        CallState done = outgoing("c1");
        done.end(CallState.EndReason.ENDED, null);
        assertFalse("cuộc đã kết thúc: sự kiện đến muộn vô hại", CallSignals.apply(done, event(CallSignals.REJECTED, "c1"), NOW));
        assertEquals(CallState.EndReason.ENDED, done.endReason);
    }

    @Test
    public void malformedEventsAreIgnored() {
        CallState s = outgoing("c1");
        assertFalse(CallSignals.apply(s, null, NOW));
        assertFalse(CallSignals.apply(s, event(null, "c1"), NOW));
        assertFalse(CallSignals.apply(s, event(CallSignals.ENDED, null), NOW));
        assertFalse(CallSignals.apply(s, event("KIEU_LA", "c1"), NOW));
        assertEquals(CallState.Phase.OUTGOING, s.phase);
    }

    @Test
    public void inviteWithoutPeerStillRings() {
        CallState s = new CallState();
        CallEvent e = event(CallSignals.INVITE, "c1");
        e.peer = null;

        assertTrue(CallSignals.apply(s, e, NOW));
        assertEquals("", s.peerName);
        assertEquals(0, s.peerId);
    }

    @Test
    public void infoStatusBecomesTheMatchingEvent() {
        assertEquals(CallSignals.ACCEPTED, CallSignals.fromInfo(info("ACCEPTED")).type);
        assertEquals(CallSignals.REJECTED, CallSignals.fromInfo(info("REJECTED")).type);
        assertEquals("người kia bận cũng là không nghe được", CallSignals.REJECTED, CallSignals.fromInfo(info("BUSY")).type);
        assertEquals(CallSignals.CANCELLED, CallSignals.fromInfo(info("CANCELLED")).type);
        assertEquals(CallSignals.EXPIRED, CallSignals.fromInfo(info("EXPIRED")).type);
        assertEquals(CallSignals.ENDED, CallSignals.fromInfo(info("ENDED")).type);
        assertNull("còn đổ chuông thì không có gì để áp", CallSignals.fromInfo(info("RINGING")));
        assertNull(CallSignals.fromInfo(null));
    }

    @Test
    public void resyncAfterMissingEventConnectsTheCaller() {
        CallState s = outgoing("c1");
        CallInfo info = info("ACCEPTED");
        info.callId = "c1";
        RtcCredentials c = new RtcCredentials();
        c.channel = "pu1";
        info.agora = c;

        assertTrue(CallSignals.apply(s, CallSignals.fromInfo(info), NOW));
        assertEquals(CallState.Phase.CONNECTED, s.phase);
    }

    @Test
    public void parseMillisHandlesBadInput() {
        assertEquals(0, CallSignals.parseMillis(null));
        assertEquals(0, CallSignals.parseMillis(""));
        assertEquals(0, CallSignals.parseMillis("hom-qua"));
        assertEquals(1793525460000L, CallSignals.parseMillis("2026-11-01T09:31:00Z"));
    }

    @Test
    public void copyIsIndependentFromTheOriginal() {
        CallState s = connected("c1");
        CallState copy = s.copy();

        s.micOn = false;
        s.end(CallState.EndReason.ENDED, null);

        assertEquals(CallState.Phase.CONNECTED, copy.phase);
        assertTrue(copy.micOn);
        assertNotNull(copy.credentials);
    }

    private static CallEvent peerMedia(String callId, Boolean mic, Boolean camera) {
        CallEvent e = event(CallSignals.PEER_MEDIA, callId);
        e.mic = mic;
        e.camera = camera;
        return e;
    }

    @Test
    public void peerMediaUpdatesBothFlagsWhileConnected() {
        CallState s = connected("c1");

        assertTrue(CallSignals.apply(s, peerMedia("c1", false, true), NOW));
        assertTrue(s.isPeerMicOff());
        assertFalse(s.isPeerCameraOff());

        // sự kiện mang trạng thái ĐẦY ĐỦ: bật lại mic, tắt camera ghi đè cả hai
        assertTrue(CallSignals.apply(s, peerMedia("c1", true, false), NOW));
        assertFalse(s.isPeerMicOff());
        assertTrue(s.isPeerCameraOff());
        assertEquals(CallState.Phase.CONNECTED, s.phase);   // chỉ đổi cờ, không đổi giai đoạn
    }

    @Test
    public void repeatedPeerMediaEventDoesNotRedraw() {
        CallState s = connected("c1");
        assertTrue(CallSignals.apply(s, peerMedia("c1", false, true), NOW));

        assertFalse(CallSignals.apply(s, peerMedia("c1", false, true), NOW));
    }

    @Test
    public void unknownPeerMediaCountsAsOn() {
        CallState s = connected("c1");

        assertFalse(s.isPeerMicOff());            // null = người kia chưa báo
        assertFalse(s.isPeerCameraOff());
        assertTrue(CallSignals.apply(s, peerMedia("c1", false, null), NOW));
        assertTrue(s.isPeerMicOff());
        assertFalse(s.isPeerCameraOff());
    }

    @Test
    public void peerMediaIgnoredWhenNotConnectedOrForAnotherCall() {
        CallState ringing = outgoing("c1");
        assertFalse(CallSignals.apply(ringing, peerMedia("c1", false, false), NOW));
        assertFalse(ringing.isPeerMicOff());

        CallState s = connected("c1");
        assertFalse(CallSignals.apply(s, peerMedia("khac", false, false), NOW));
        assertFalse(s.isPeerMicOff());

        CallState idle = new CallState();
        assertFalse(CallSignals.apply(idle, peerMedia("c1", false, false), NOW));
    }

    @Test
    public void newCallForgetsThePreviousPeerMedia() {
        CallState s = connected("c1");
        CallSignals.apply(s, peerMedia("c1", false, false), NOW);

        s.begin(CallState.Phase.OUTGOING, "c2", 6, 9, "Hana", null, NOW + 60_000);
        assertFalse(s.isPeerMicOff());
        assertFalse(s.isPeerCameraOff());

        CallSignals.apply(s, accepted("c2", true), NOW);
        CallSignals.apply(s, peerMedia("c2", false, false), NOW);
        s.end(CallState.EndReason.ENDED, null);
        assertNull(s.peerMic);
        assertNull(s.peerCamera);
    }

    @Test
    public void copyKeepsPeerMedia() {
        CallState s = connected("c1");
        CallSignals.apply(s, peerMedia("c1", false, false), NOW);

        CallState copy = s.copy();

        assertTrue(copy.isPeerMicOff());
        assertTrue(copy.isPeerCameraOff());
    }

    private static CallInfo info(String status) {
        CallInfo info = new CallInfo();
        info.callId = "c1";
        info.status = status;
        return info;
    }
}
