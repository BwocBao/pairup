package com.pairup.ai.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Việc nền định kỳ: đóng (ABANDONED) các buổi luyện AI bị bỏ quên, xem {@link AiSessionService#abandonIdle()}. Mặc định mỗi phút một lần;
 * ngưỡng "không hoạt động" là pairup.ai.session-idle-timeout (30 phút). Không có việc này thì một người thoát app giữa buổi sẽ bị coi là
 * "đang luyện AI" mãi, không ghép cặp hay nhận cuộc gọi được.
 */
@Component
public class AiSessionSweeper {

    private static final Logger log = LoggerFactory.getLogger(AiSessionSweeper.class);

    private final AiSessionService sessions;

    public AiSessionSweeper(AiSessionService sessions) {
        this.sessions = sessions;
    }

    @Scheduled(fixedDelayString = "${pairup.ai.sweep-interval:PT1M}", initialDelayString = "${pairup.ai.sweep-initial-delay:PT1M}")
    public void sweep() {
        try {
            int closed = sessions.abandonIdle();
            if (closed > 0) {
                log.info("Quét buổi luyện AI: đóng {} buổi bị bỏ quên", closed);
            }
        } catch (RuntimeException e) {
            log.warn("Quét buổi luyện AI lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }
}
