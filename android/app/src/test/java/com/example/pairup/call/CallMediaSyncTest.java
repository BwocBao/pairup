package com.example.pairup.call;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Quy tắc báo mic, camera lên server: chỉ gửi phần chênh, một lời gọi bay một lúc, lỗi thì lần sau gửi đủ, và cuối cùng server luôn khớp với app. */
public class CallMediaSyncTest {

    /** Server giả: giữ mic, camera của mình, áp từng lời gọi (kể cả khi app sẽ nhận lỗi, như câu trả lời bị lạc). */
    private static final class FakeServer {
        boolean mic = true;
        boolean camera = true;

        void apply(CallMediaSync.Request r) {
            if (r.mic != null) {
                mic = r.mic;
            }
            if (r.camera != null) {
                camera = r.camera;
            }
        }
    }

    @Test
    public void nothingToSendWhenBothStayOn() {
        assertNull(new CallMediaSync().next(true, true));
    }

    @Test
    public void sendsOnlyTheFieldThatChanged() {
        CallMediaSync sync = new CallMediaSync();

        CallMediaSync.Request r = sync.next(false, true);

        assertNotNull(r);
        assertEquals(Boolean.FALSE, r.mic);
        assertNull(r.camera);
    }

    @Test
    public void onlyOneRequestInFlightAndTheNewerChangeGoesAfterTheAnswer() {
        CallMediaSync sync = new CallMediaSync();
        CallMediaSync.Request first = sync.next(false, true);

        assertNull(sync.next(false, false));           // đang chờ lời gọi đầu: chưa gửi gì thêm

        sync.onSuccess(first);
        CallMediaSync.Request second = sync.next(false, false);
        assertNotNull(second);
        assertNull(second.mic);                        // mic đã báo rồi
        assertEquals(Boolean.FALSE, second.camera);
    }

    @Test
    public void fourQuickTogglesEndWithTheServerMatchingTheApp() {
        // đúng chuỗi đã làm lộ lỗi trên emulator: tắt mic, tắt camera, bật mic, bật camera
        CallMediaSync sync = new CallMediaSync();
        FakeServer server = new FakeServer();
        boolean mic = true;
        boolean camera = true;
        boolean[][] taps = {{false, true}, {false, false}, {true, false}, {true, true}};
        for (boolean[] state : taps) {
            mic = state[0];
            camera = state[1];
            CallMediaSync.Request r = sync.next(mic, camera);
            if (r != null) {
                server.apply(r);
                sync.onSuccess(r);
            }
            assertEquals("mic sau lần bấm", mic, server.mic);
            assertEquals("camera sau lần bấm", camera, server.camera);
        }
    }

    @Test
    public void afterAnErrorTheNextRequestCarriesBothFields() {
        CallMediaSync sync = new CallMediaSync();
        CallMediaSync.Request lost = sync.next(false, true);
        sync.onError();                                // không biết server đã nhận hay chưa

        CallMediaSync.Request retry = sync.next(false, true);   // trạng thái của mình không đổi

        assertNotNull(retry);
        assertEquals(Boolean.FALSE, retry.mic);
        assertEquals(Boolean.TRUE, retry.camera);
        assertTrue(lost != retry);
    }

    @Test
    public void serverConvergesEvenWhenAnAnswerIsLostAfterTheServerApplied() {
        CallMediaSync sync = new CallMediaSync();
        FakeServer server = new FakeServer();

        CallMediaSync.Request r1 = sync.next(false, true);
        server.apply(r1);                              // server đã nhận...
        sync.onError();                                // ...nhưng app không nhận được câu trả lời

        CallMediaSync.Request r2 = sync.next(true, true);        // người dùng bật mic lại
        assertNotNull(r2);                             // phải gửi: app không chắc server đang giữ gì
        server.apply(r2);
        sync.onSuccess(r2);

        assertTrue(server.mic);
        assertTrue(server.camera);
    }

    @Test
    public void resetStartsFromBothOnAndClearsAnyRequestInFlight() {
        CallMediaSync sync = new CallMediaSync();
        sync.next(false, true);                        // đang bay, chưa có kết quả
        sync.reset();                                  // cuộc gọi mới

        CallMediaSync.Request r = sync.next(false, true);

        assertNotNull(r);                              // không bị chặn bởi lời gọi của cuộc trước
        assertEquals(Boolean.FALSE, r.mic);
        assertNull(r.camera);
    }

    @Test
    public void micTurnedOffBeforeJoiningIsReportedOnceJoined() {
        // tắt mic lúc còn đổ chuông: server chưa biết, vào phòng xong phải báo bù
        CallMediaSync sync = new CallMediaSync();
        sync.reset();

        CallMediaSync.Request r = sync.next(false, true);

        assertNotNull(r);
        assertEquals(Boolean.FALSE, r.mic);
    }
}
