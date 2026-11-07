package com.example.pairup.call;

import androidx.annotation.Nullable;

/**
 * Quyết định KHI NÀO và GỬI GÌ khi báo server mic, camera của mình trong một cuộc gọi ({@code PUT /api/calls/{id}/status}), để máy kia hiện "đã tắt mic, camera".
 * Lớp thuần (không dùng Android) để kiểm thử trên JVM; {@link CallController} chỉ việc gọi mạng theo kết quả của {@link #next}.
 *
 * <p>Quy tắc: (1) chỉ MỘT lời gọi bay một lúc, xong mới gửi tiếp nếu trong lúc chờ mình bấm thêm, để hai lần bấm nhanh không tới server sai thứ tự và làm máy kia hiện
 * trạng thái cũ; (2) chỉ gửi trường KHÁC với điều server đã biết (mới vào phòng thì server coi như mình bật cả hai); (3) gọi lỗi thì KHÔNG biết server đã nhận hay chưa
 * (có thể đã nhận mà câu trả lời lạc mất), nên coi như chưa biết gì và lần sau gửi ĐỦ cả hai trường.</p>
 */
public final class CallMediaSync {

    /** Một lời gọi cần gửi. {@code mic} và {@code camera} là null khi không cần gửi trường đó; {@code micNow} và {@code cameraNow} là trạng thái đầy đủ lúc gửi. */
    public static final class Request {
        @Nullable
        public final Boolean mic;
        @Nullable
        public final Boolean camera;
        final boolean micNow;
        final boolean cameraNow;

        Request(@Nullable Boolean mic, @Nullable Boolean camera, boolean micNow, boolean cameraNow) {
            this.mic = mic;
            this.camera = camera;
            this.micNow = micNow;
            this.cameraNow = cameraNow;
        }
    }

    /** Điều server đang biết về mình; null = không chắc (lần gọi trước lỗi). */
    @Nullable
    private Boolean knownMic = true;
    @Nullable
    private Boolean knownCamera = true;
    private boolean inFlight;

    /** Bắt đầu một cuộc gọi mới (hoặc vừa vào phòng): server coi như mình bật cả hai, không có lời gọi nào đang bay. */
    public void reset() {
        knownMic = true;
        knownCamera = true;
        inFlight = false;
    }

    /**
     * Trạng thái hiện tại của mình là {@code micOn}, {@code cameraOn}: có cần gửi gì không? Trả null nếu không (không có gì khác, hoặc đang có lời gọi bay).
     * Khi trả về một {@link Request} thì coi như lời gọi đã được gửi: phải báo kết quả bằng {@link #onSuccess} hoặc {@link #onError}.
     */
    @Nullable
    public Request next(boolean micOn, boolean cameraOn) {
        if (inFlight) {
            return null;
        }
        Boolean mic = knownMic == null || knownMic != micOn ? Boolean.valueOf(micOn) : null;
        Boolean camera = knownCamera == null || knownCamera != cameraOn ? Boolean.valueOf(cameraOn) : null;
        if (mic == null && camera == null) {
            return null;
        }
        inFlight = true;
        return new Request(mic, camera, micOn, cameraOn);
    }

    /** Server đã nhận: giờ biết chắc nó đang giữ trạng thái của lúc gửi. */
    public void onSuccess(Request sent) {
        inFlight = false;
        knownMic = sent.micNow;
        knownCamera = sent.cameraNow;
    }

    /** Gọi lỗi: không biết server đang giữ gì, lần sau gửi đủ cả hai trường. */
    public void onError() {
        inFlight = false;
        knownMic = null;
        knownCamera = null;
    }
}
