package com.pairup.push.service;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.SendResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Gửi thông báo đẩy THẬT qua Firebase Cloud Messaging bằng Firebase Admin SDK. Chỉ được tạo khi pairup.push.mode = fcm.
 *
 * Server đăng nhập với Firebase bằng FILE KHÓA service account (JSON tải ở Firebase Console, Cài đặt dự án, Tài khoản dịch vụ).
 * File này là chìa khóa gửi thông báo cho mọi máy của dự án, nên: để NGOÀI thư mục dự án, trỏ tới bằng biến môi trường
 * FIREBASE_CREDENTIALS_FILE, tuyệt đối không commit hay dán vào chat.
 *
 * Thiếu file khi đã bật fcm thì CHẠY LÊN LÀ BÁO LỖI NGAY (đóng cửa khi lỗi), không để server chạy yên rồi cuộc gọi đến âm thầm không đổ chuông.
 */
@Component
@ConditionalOnProperty(prefix = "pairup.push", name = "mode", havingValue = "fcm")
public class FirebasePushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(FirebasePushSender.class);

    private final FirebaseMessaging messaging;

    public FirebasePushSender(@Value("${pairup.push.firebase-credentials-file:}") String credentialsFile) throws IOException {
        if (credentialsFile == null || credentialsFile.isBlank()) {
            throw new IllegalStateException("PUSH_MODE=fcm nhưng chưa đặt FIREBASE_CREDENTIALS_FILE (đường dẫn tới file khóa service account)");
        }
        try (InputStream in = Files.newInputStream(Path.of(credentialsFile))) {
            FirebaseOptions options = FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(in)).build();
            // tên riêng cho mỗi lần tạo: FirebaseApp mặc định chỉ khởi tạo được một lần trong cả tiến trình
            this.messaging = FirebaseMessaging.getInstance(FirebaseApp.initializeApp(options, "pairup-" + UUID.randomUUID()));
        }
    }

    @Override
    public List<String> send(List<String> tokens, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey) {
        AndroidConfig.Builder androidBuilder = AndroidConfig.builder()
                .setPriority(urgent ? AndroidConfig.Priority.HIGH : AndroidConfig.Priority.NORMAL)
                .setTtl(ttl.toMillis());
        if (collapseKey != null) {
            androidBuilder.setCollapseKey(collapseKey);
        }
        AndroidConfig android = androidBuilder.build();
        List<Message> messages = tokens.stream()
                .map(t -> Message.builder().setToken(t).putAllData(data).setAndroidConfig(android).build())
                .toList();
        List<String> dead = new ArrayList<>();
        try {
            BatchResponse result = messaging.sendEach(messages);
            for (int i = 0; i < messages.size(); i++) {
                SendResponse r = result.getResponses().get(i);
                if (r.isSuccessful()) {
                    continue;
                }
                FirebaseMessagingException e = r.getException();
                // UNREGISTERED = app đã gỡ hoặc mã đã đổi: mã này không bao giờ dùng lại được nên xóa. Lỗi khác (mạng, hạn mức) thì giữ mã.
                if (e != null && e.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED) {
                    log.info("Firebase báo mã máy hết hiệu lực (UNREGISTERED) khi gửi {}, xóa mã khỏi CSDL", data.get("type"));
                    dead.add(tokens.get(i));
                } else {
                    log.warn("Firebase từ chối thông báo {}: {} (nguyên nhân gốc: {})", data.get("type"),
                            e == null ? "không rõ" : e.getMessage(), rootCause(e));
                }
            }
        } catch (FirebaseMessagingException | RuntimeException e) {
            log.warn("Không gửi được thông báo đẩy {} tới {} máy: {} (nguyên nhân gốc: {})", data.get("type"), tokens.size(), e.toString(), rootCause(e));
        }
        return dead;
    }

    /** Nguyên nhân sâu nhất của lỗi (loại lỗi + nội dung): thông điệp bên ngoài của Firebase SDK thường chỉ ghi "Unknown error" nên khó đoán (mạng, chứng chỉ, xác thực...). */
    private static String rootCause(Throwable e) {
        if (e == null) {
            return "không có";
        }
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getName() + ": " + root.getMessage();
    }
}
