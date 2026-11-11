package com.pairup.common.ratelimit;

import com.pairup.common.error.ApiException;
import com.pairup.common.log.EventLog;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Giới hạn tần suất theo "cửa sổ cố định": mỗi khóa (ví dụ một IP, một email) chỉ được làm tối đa N lần
 * trong một khoảng thời gian. Chặn kẻ xấu thử mật khẩu hàng nghìn lần hoặc tạo tài khoản hàng loạt.
 *
 * CÁCH HOẠT ĐỘNG: mỗi khóa có một bộ đếm trong Redis.
 * 1. Mỗi lần gọi, cộng 1 vào bộ đếm (lệnh INCR; khóa chưa có thì bắt đầu từ 0).
 * 2. Nếu bộ đếm vừa thành 1 (lần đầu trong cửa sổ) thì đặt hạn sống bằng độ dài cửa sổ (lệnh EXPIRE).
 * 3. Bộ đếm vượt ngưỡng thì từ chối bằng 429. Hết hạn thì khóa tự biến mất và đếm lại từ đầu.
 *
 * HẠN CHẾ BIẾT TRƯỚC: nếu server sập đúng giữa INCR và EXPIRE thì khóa không có hạn sống. Rất hiếm; bản
 * chuyên nghiệp dùng script Lua để làm hai việc trong một bước. Ở mức dự án này ta chấp nhận.
 */
@Component
public class RateLimiter {

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Ném 429 TOO_MANY_REQUESTS nếu khóa này đã vượt {@code limit} lần trong {@code window}. */
    public void check(String key, int limit, Duration window) {
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, window);
        }
        if (count != null && count > limit) {
            // Chỉ ghi LOẠI khóa (phần trước dấu hai chấm cuối, ví dụ "rl:login:email"), KHÔNG ghi phần cuối vì đó là email hoặc IP của người dùng
            EventLog.warn("ratelimit.exceeded", "rule", key.substring(0, Math.max(key.lastIndexOf(':'), 0)), "limit", limit);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Thao tác quá nhanh, vui lòng thử lại sau");
        }
    }
}
