package com.pairup.call.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Việc nền định kỳ của cuộc gọi: đóng cuộc đổ chuông quá hạn 60 giây (EXPIRED, người nhận có mục cuộc gọi lỡ) và kết thúc cuộc đang gọi quá lâu
 * (lưới an toàn khi một máy sập). Mặc định chạy mỗi 5 giây nên "hết hạn" trễ tối đa chừng đó; app tự đếm 60 giây trên màn hình nên người dùng
 * không thấy khác biệt, và nhận hay từ chối sau hạn vẫn bị chặn ngay nhờ điều kiện expires_at trong câu SQL (không chờ lượt quét).
 *
 * Chạy an toàn nhiều bản server cùng lúc: mỗi lượt là câu UPDATE có điều kiện, một cuộc chỉ được đóng bởi đúng một bản.
 */
@Component
public class CallSweeper {

    private static final Logger log = LoggerFactory.getLogger(CallSweeper.class);

    private final CallService callService;

    public CallSweeper(CallService callService) {
        this.callService = callService;
    }

    @Scheduled(fixedDelayString = "${pairup.call.sweep-interval:PT5S}", initialDelayString = "${pairup.call.sweep-initial-delay:PT10S}")
    public void sweep() {
        try {
            int expired = callService.expireDue();
            int ended = callService.endStale();
            if (expired > 0 || ended > 0) {
                log.info("Quét cuộc gọi: {} cuộc hết hạn đổ chuông, {} cuộc đang gọi quá lâu bị kết thúc", expired, ended);
            }
        } catch (RuntimeException e) {
            log.warn("Quét cuộc gọi lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }
}
