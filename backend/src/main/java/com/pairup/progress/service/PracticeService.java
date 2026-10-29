package com.pairup.progress.service;

import com.pairup.progress.repository.DailyActivityRepository;
import com.pairup.progress.repository.PracticeLogRepository;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GHI NHẬN MỘT BUỔI LUYỆN ĐÃ KẾT THÚC: cộng thời gian vào mục tiêu của ngày và tính chuỗi ngày.
 *
 * Đây là CỔNG DUY NHẤT: các chức năng sinh ra buổi luyện (gia sư AI, ghép cặp, gọi cho bạn) chỉ cần gọi {@link #record} một lần khi
 * buổi luyện kết thúc, mọi phần còn lại (mục tiêu, chuỗi, danh sách chi tiết) tự chạy. Với buổi luyện với người, gọi cho CẢ HAI người
 * (mỗi người một lần, người kia là peerId của mình). Buổi đang diễn ra chưa được tính; chỉ tính khi kết thúc.
 */
@Service
public class PracticeService {

    /** Loại buổi luyện. */
    public enum Kind { AI, HUMAN }

    /**
     * Một buổi luyện đã kết thúc. {@code sourceRef} là mã buổi gốc (mã phiên AI, mã cuộc gọi...): gọi lại với cùng mã không cộng thêm.
     * AI cần topic; HUMAN cần peerId.
     */
    public record Practice(long userId, Kind kind, String topic, Long peerId, int seconds, Instant endedAt, String sourceRef) {
        public Practice {
            if (kind == Kind.AI && (topic == null || topic.isBlank())) {
                throw new IllegalArgumentException("Buổi luyện AI cần có chủ đề");
            }
            if (kind == Kind.HUMAN && peerId == null) {
                throw new IllegalArgumentException("Buổi luyện với người cần có người cùng luyện");
            }
            if (sourceRef == null || sourceRef.isBlank() || sourceRef.length() > 64) {
                throw new IllegalArgumentException("Mã buổi gốc không hợp lệ");
            }
        }
    }

    private final PracticeLogRepository logs;
    private final DailyActivityRepository days;
    private final UserRepository users;
    private final GoalCalendar calendar;

    @Value("${pairup.goal.min-session-seconds:30}") private int minSessionSeconds;

    public PracticeService(PracticeLogRepository logs, DailyActivityRepository days, UserRepository users, GoalCalendar calendar) {
        this.logs = logs;
        this.days = days;
        this.users = users;
        this.calendar = calendar;
    }

    /**
     * Các bước (cùng MỘT giao dịch, hoặc cả bốn xong hoặc không bước nào):
     * 1. Buổi quá ngắn (dưới ngưỡng, mặc định 30 giây) bị bỏ qua, chống gian lận chuỗi bằng cuộc gọi chớp nhoáng.
     * 2. Ghi vào nhật ký bằng "thêm nếu chưa có"; đã có (cùng người, cùng mã buổi gốc) thì dừng, không cộng lần hai.
     * 3. Mở dòng của ngày (nếu chưa có thì KHÓA mục tiêu hiện tại vào đó) rồi cộng giây bằng một câu UPDATE nguyên tử.
     * 4. Nếu lần cộng này làm tổng vừa đủ mục tiêu thì đánh dấu đã đạt và tăng chuỗi. Câu đánh dấu chỉ "thắng" đúng một lần trong ngày
     *    kể cả khi nhiều buổi kết thúc cùng lúc, nên chuỗi không thể tăng hai lần.
     *
     * @return true nếu buổi này được tính; false nếu quá ngắn hoặc đã ghi từ trước
     */
    @Transactional
    public boolean record(Practice p) {
        if (p.seconds() < minSessionSeconds) {
            return false;
        }
        LocalDate day = calendar.dayOf(p.endedAt());
        Instant startedAt = p.endedAt().minus(Duration.ofSeconds(p.seconds()));
        int inserted = logs.insertIfAbsent(p.userId(), day, p.kind().name(),
                p.kind() == Kind.AI ? p.topic().trim() : null,
                p.kind() == Kind.HUMAN ? p.peerId() : null,
                p.seconds(), startedAt, p.endedAt(), p.sourceRef());
        if (inserted == 0) {
            return false;
        }
        days.openDay(p.userId(), day);
        boolean ai = p.kind() == Kind.AI;
        days.addSeconds(p.userId(), day, ai ? p.seconds() : 0, ai ? 0 : p.seconds(), ai ? 1 : 0, ai ? 0 : 1);
        if (days.markReached(p.userId(), day) == 1) {
            users.advanceStreak(p.userId(), day);
        }
        return true;
    }

    /** XÓA toàn bộ dữ liệu luyện tập và chuỗi của một người (chỉ dùng cho công cụ phát triển, để thử lại từ đầu). */
    @Transactional
    public void resetAll(long userId) {
        logs.deleteAllOf(userId);
        days.deleteAllOf(userId);
        users.resetStreak(userId);
    }
}
