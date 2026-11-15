package com.example.pairup.call;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.RtcCredentials;
import io.agora.rtc2.ChannelMediaOptions;
import io.agora.rtc2.Constants;
import io.agora.rtc2.IRtcEngineEventHandler;
import io.agora.rtc2.RtcEngine;
import io.agora.rtc2.RtcEngineConfig;
import io.agora.rtc2.video.VideoCanvas;

/**
 * Một phiên trong phòng gọi Agora: tạo engine, vào phòng bằng thông tin server đã ký, hiển thị hình hai bên, bật/tắt mic và camera, gia hạn token, rời phòng.
 *
 * <p>Chỉ bọc SDK, không biết gì về lời mời hay API: {@link CallController} điều khiển. Mọi sự kiện của SDK (chạy trên luồng riêng của Agora) được chuyển
 * sang MAIN thread trước khi tới {@link Callbacks}. Mỗi cuộc gọi tạo một đối tượng mới và {@link #leave()} hủy hẳn engine, nên không rò tài nguyên camera/mic sau khi gác máy.</p>
 *
 * <p>{@code uid} của người kia trong phòng luôn bằng mã người dùng của họ (server ký token theo quy ước đó), nên hình của họ được gắn theo {@code remoteUid}
 * từ đầu, không cần chờ SDK báo họ vào phòng.</p>
 */
public final class AgoraCall {

    private static final String TAG = "AgoraCall";

    public interface Callbacks {
        /** Người kia đã vào phòng. */
        void onRemoteJoined();

        /** Người kia đã rời phòng hoặc mất mạng. */
        void onRemoteLeft();

        /** Token sắp hết hạn: cần xin token mới ở server rồi gọi {@link AgoraCall#renewToken}. */
        void onTokenWillExpire();

        /** Không vào được phòng (token sai, mất mạng kéo dài...). */
        void onFailed(@NonNull String reason);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final RtcEngine engine;
    private final RtcCredentials credentials;
    private final int remoteUid;
    private final Callbacks callbacks;
    private boolean left;

    /** @throws Exception nếu khởi tạo SDK thất bại (App ID sai, thiếu thư viện hệ thống...). */
    public AgoraCall(@NonNull Context context, @NonNull RtcCredentials credentials, int remoteUid, @NonNull Callbacks callbacks) throws Exception {
        this.credentials = credentials;
        this.remoteUid = remoteUid;
        this.callbacks = callbacks;

        RtcEngineConfig config = new RtcEngineConfig();
        config.mContext = context.getApplicationContext();
        config.mAppId = credentials.appId;
        config.mChannelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION;
        config.mEventHandler = new IRtcEngineEventHandler() {
            @Override
            public void onUserJoined(int uid, int elapsed) {
                if (uid == AgoraCall.this.remoteUid) {
                    main.post(() -> {
                        if (!left) {
                            callbacks.onRemoteJoined();
                        }
                    });
                }
            }

            @Override
            public void onUserOffline(int uid, int reason) {
                if (uid == AgoraCall.this.remoteUid) {
                    main.post(() -> {
                        if (!left) {
                            callbacks.onRemoteLeft();
                        }
                    });
                }
            }

            @Override
            public void onTokenPrivilegeWillExpire(String token) {
                main.post(() -> {
                    if (!left) {
                        callbacks.onTokenWillExpire();
                    }
                });
            }

            /** Chỉ trạng thái FAILED (SDK hết cách nối) mới báo hỏng; các trạng thái khác (ví dụ đang tự nối lại) chỉ ghi log. */
            @Override
            public void onConnectionStateChanged(int state, int reason) {
                Log.i(TAG, "kết nối Agora: state=" + state + " reason=" + reason);
                if (state == Constants.CONNECTION_STATE_FAILED) {
                    main.post(() -> {
                        if (!left) {
                            callbacks.onFailed("connection failed, reason=" + reason);
                        }
                    });
                }
            }

            @Override
            public void onError(int err) {
                Log.w(TAG, "lỗi Agora: " + err);
            }
        };
        engine = RtcEngine.create(config);
        engine.enableVideo();
        engine.enableAudio();
        engine.setEnableSpeakerphone(true);
    }

    /** Vào phòng bằng thông tin server ký. @return false nếu SDK từ chối ngay (tham số sai). */
    public boolean join() {
        engine.startPreview();
        ChannelMediaOptions options = new ChannelMediaOptions();
        options.channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION;
        options.clientRoleType = Constants.CLIENT_ROLE_BROADCASTER;
        options.publishMicrophoneTrack = true;
        options.publishCameraTrack = true;
        options.autoSubscribeAudio = true;
        options.autoSubscribeVideo = true;
        String token = credentials.token == null || credentials.token.isEmpty() ? null : credentials.token;
        int result = engine.joinChannel(token, credentials.channel, credentials.uid, options);
        if (result != 0) {
            Log.w(TAG, "joinChannel trả " + result);
        }
        return result == 0;
    }

    /** Gắn hình của mình và của người kia vào hai khung (gọi lại mỗi lần màn gọi hiện ra: SurfaceView cũ đã bị hủy cùng màn hình). */
    public void attach(@Nullable FrameLayout local, @Nullable FrameLayout remote) {
        if (left) {
            return;
        }
        if (local != null) {
            SurfaceView view = newSurface(local);
            engine.setupLocalVideo(new VideoCanvas(view, Constants.RENDER_MODE_HIDDEN, 0));
        }
        if (remote != null) {
            SurfaceView view = newSurface(remote);
            engine.setupRemoteVideo(new VideoCanvas(view, Constants.RENDER_MODE_HIDDEN, remoteUid));
        }
    }

    /** Tháo hình khỏi các khung (màn gọi bị đóng nhưng cuộc gọi vẫn tiếp tục bằng tiếng). */
    public void detach() {
        if (left) {
            return;
        }
        engine.setupLocalVideo(new VideoCanvas(null, Constants.RENDER_MODE_HIDDEN, 0));
        engine.setupRemoteVideo(new VideoCanvas(null, Constants.RENDER_MODE_HIDDEN, remoteUid));
    }

    public void setMic(boolean on) {
        if (!left) {
            engine.muteLocalAudioStream(!on);
        }
    }

    public void setCamera(boolean on) {
        if (!left) {
            engine.enableLocalVideo(on);
            engine.muteLocalVideoStream(!on);
        }
    }

    public void renewToken(@NonNull String token) {
        if (!left && !token.isEmpty()) {
            engine.renewToken(token);
        }
    }

    /** Rời phòng và hủy engine (giải phóng camera, micro). Gọi lặp lại vô hại. */
    public void leave() {
        if (left) {
            return;
        }
        left = true;
        engine.stopPreview();
        engine.leaveChannel();
        // RtcEngine.destroy() chờ SDK dọn xong nên có thể mất vài trăm mili giây: không chặn main thread
        new Thread(RtcEngine::destroy, "agora-destroy").start();
    }

    private static SurfaceView newSurface(@NonNull FrameLayout container) {
        container.removeAllViews();
        SurfaceView view = new SurfaceView(container.getContext());
        container.addView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return view;
    }
}
