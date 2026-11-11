package com.pairup.common.log;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * Ghi MỘT SỰ KIỆN nghiệp vụ ra log theo khuôn chung: tên sự kiện dạng "nhóm.hành_động" (ví dụ {@code auth.login.success}, {@code call.started})
 * kèm các cặp tên-giá trị. Mục đích là để mọi sự kiện đều tìm và đếm được bằng tên (trong Loki: {@code event="auth.login.failed"}), thay vì
 * phải đoán câu chữ của từng dòng log.
 *
 * Mỗi sự kiện ghi ra hai nơi trong CÙNG dòng log:
 *  - câu chữ của dòng log: {@code "auth.login.failed reason=wrong_password ip=1.2.3.4"} (đọc được ngay trên màn hình, kể cả khi chưa bật JSON);
 *  - các trường riêng (key-value) của dòng log: khi bật log JSON (LOGGING_STRUCTURED_FORMAT_CONSOLE) mỗi cặp là một trường để lọc.
 * Dòng log còn mang sẵn requestId, userId, ip của yêu cầu đang xử lý (xem RequestLogFilter) nên không cần truyền lại.
 *
 * QUY TẮC AN TOÀN, người gọi phải giữ: KHÔNG đưa vào mật khẩu, token, mã 6 số, nội dung tin nhắn; email phải qua {@link LogMask#email}.
 * Giá trị chữ được làm sạch (bỏ xuống dòng và ký tự điều khiển, cắt ngắn) để người dùng không chèn được dòng log giả.
 *
 * Dùng: {@code EventLog.info("call.started", "callId", id, "callerId", me)}; tham số xếp theo cặp (tên, giá trị).
 */
public final class EventLog {

    /** Tên logger riêng cho sự kiện, để chỉnh mức log hoặc lọc riêng khi cần. */
    private static final Logger LOG = LoggerFactory.getLogger("pairup.event");
    private static final int MAX_VALUE = 200;

    private EventLog() {
    }

    /** Sự kiện bình thường (đăng nhập thành công, bắt đầu cuộc gọi...). */
    public static void info(String event, Object... fields) {
        emit(LOG.atInfo(), event, fields);
    }

    /** Sự kiện đáng chú ý nhưng không phải lỗi hệ thống (đăng nhập thất bại, bị chặn do vượt giới hạn, dùng lại refresh token...). */
    public static void warn(String event, Object... fields) {
        emit(LOG.atWarn(), event, fields);
    }

    private static void emit(LoggingEventBuilder builder, String event, Object... fields) {
        StringBuilder message = new StringBuilder(event);
        builder = builder.addKeyValue("event", event);
        // Tham số theo cặp (tên, giá trị); thừa một phần tử lẻ ở cuối thì bỏ qua. Giá trị null thì bỏ cả cặp.
        for (int i = 0; i + 1 < fields.length; i += 2) {
            Object value = fields[i + 1];
            if (value == null) {
                continue;
            }
            String key = String.valueOf(fields[i]);
            Object safe = value instanceof Number || value instanceof Boolean ? value : clean(value.toString());
            builder = builder.addKeyValue(key, safe);
            message.append(' ').append(key).append('=').append(safe);
        }
        builder.log(message.toString());
    }

    /** Bỏ xuống dòng và ký tự điều khiển (thay bằng dấu cách), cắt còn tối đa {@value #MAX_VALUE} ký tự. */
    static String clean(String value) {
        StringBuilder out = new StringBuilder(Math.min(value.length(), MAX_VALUE));
        for (int i = 0; i < value.length() && out.length() < MAX_VALUE; i++) {
            char c = value.charAt(i);
            out.append(Character.isISOControl(c) ? ' ' : c);
        }
        return out.toString();
    }
}
