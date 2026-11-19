package com.pairup.report.triage;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cấu hình nối tới {@code ml-service} (bộ phân loại tin độc hại tự huấn luyện, xem docs/ml-service.md).
 *
 * <ul>
 *   <li>{@code pairup.ml.mode}: {@code off} (mặc định: báo cáo KHÔNG được chấm, {@code ai_status} giữ NONE) hoặc {@code http} (chấm bằng ml-service).</li>
 *   <li>{@code pairup.ml.base-url}: địa chỉ ml-service, ví dụ http://ml-service:8000 trong Docker Compose.</li>
 *   <li>{@code pairup.ml.connect-timeout}, {@code pairup.ml.read-timeout}: thời gian chờ nối và chờ trả lời (quá hạn là lỗi tạm thời, việc được thử lại).</li>
 *   <li>{@code pairup.ml.max-messages}: số tin gần nhất của cuộc trò chuyện được xét (khớp 200 tin admin thấy trong chi tiết báo cáo).</li>
 *   <li>{@code pairup.ml.listener-enabled}: có chạy bộ nhận hàng đợi report.triage không. Mặc định bật khi mode=http. Test tắt riêng để tự gọi worker.</li>
 * </ul>
 */
@Component
public class MlSettings {

    private final String mode;
    private final String baseUrl;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final int maxMessages;
    private final boolean listenerEnabled;

    public MlSettings(@Value("${pairup.ml.mode:off}") String mode,
                      @Value("${pairup.ml.base-url:http://localhost:8000}") String baseUrl,
                      @Value("${pairup.ml.connect-timeout:PT2S}") Duration connectTimeout,
                      @Value("${pairup.ml.read-timeout:PT10S}") Duration readTimeout,
                      @Value("${pairup.ml.max-messages:200}") int maxMessages,
                      @Value("${pairup.ml.listener-enabled:}") String listenerEnabled) {
        if (!mode.equals("off") && !mode.equals("http")) {
            throw new IllegalStateException("pairup.ml.mode phải là off hoặc http, đang là: " + mode);
        }
        this.mode = mode;
        this.baseUrl = baseUrl;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.maxMessages = Math.max(1, Math.min(maxMessages, 500));
        this.listenerEnabled = listenerEnabled.isBlank() ? mode.equals("http") : Boolean.parseBoolean(listenerEnabled);
    }

    /** Báo cáo mới có được chấm điểm AI không. */
    public boolean enabled() {
        return mode.equals("http");
    }

    /** Có chạy bộ nhận hàng đợi report.triage không (dùng trong SpEL của @RabbitListener). */
    public boolean listenerEnabled() {
        return listenerEnabled;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public Duration connectTimeout() {
        return connectTimeout;
    }

    public Duration readTimeout() {
        return readTimeout;
    }

    public int maxMessages() {
        return maxMessages;
    }
}
