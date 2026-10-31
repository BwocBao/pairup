package com.pairup.match.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Việc nền định kỳ của ghép cặp (mặc định 2 giây một lượt): ghép những người đang chờ, dọn người chờ đã mất kết nối, và theo dõi mất kết nối
 * trong các buổi đang diễn ra. Lượt nào lỗi chỉ ghi log, lượt sau thử lại. Chạy an toàn khi nhiều lượt cùng lúc: việc chốt cặp và kết thúc buổi
 * đều là thao tác có điều kiện, đúng một bên thắng.
 */
@Component
public class MatchSweeper {

    private static final Logger log = LoggerFactory.getLogger(MatchSweeper.class);

    private final MatchMaker maker;
    private final MatchPresence presence;

    public MatchSweeper(MatchMaker maker, MatchPresence presence) {
        this.maker = maker;
        this.presence = presence;
    }

    @Scheduled(fixedDelayString = "${pairup.match.sweep-interval:PT2S}", initialDelayString = "${pairup.match.sweep-initial-delay:PT10S}")
    public void sweep() {
        try {
            int paired = maker.sweep();
            int ended = presence.sweep();
            if (paired > 0 || ended > 0) {
                log.info("Quét ghép cặp: {} cặp mới, {} buổi bị kết thúc vì mất kết nối", paired, ended);
            }
        } catch (RuntimeException e) {
            log.warn("Quét ghép cặp lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }
}
