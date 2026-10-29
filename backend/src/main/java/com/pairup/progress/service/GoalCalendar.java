package com.pairup.progress.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Nơi DUY NHẤT quyết định "hôm nay" là ngày nào. Ngày luyện và chuỗi tính theo giờ Việt Nam (mặc định Asia/Ho_Chi_Minh), không phải
 * giờ máy chủ hay giờ của điện thoại, nên "trước 24:00 hôm nay" luôn nghĩa là 24:00 giờ Việt Nam dù máy chủ đặt ở múi giờ nào.
 * Một buổi luyện được tính vào ngày LÚC KẾT THÚC của nó (buổi bắt đầu 23:55 và kết thúc 00:10 tính cho ngày mới).
 */
@Component
public class GoalCalendar {

    private final ZoneId zone;

    public GoalCalendar(@Value("${pairup.goal.zone:Asia/Ho_Chi_Minh}") String zone) {
        this.zone = ZoneId.of(zone);
    }

    public LocalDate today() {
        return LocalDate.now(zone);
    }

    /** Ngày (giờ Việt Nam) chứa thời điểm {@code instant}. */
    public LocalDate dayOf(Instant instant) {
        return instant.atZone(zone).toLocalDate();
    }

    public ZoneId zone() {
        return zone;
    }
}
