package com.pairup.auth.service;

import com.pairup.auth.repository.EmailCodeRepository;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Việc dọn định kỳ (mặc định mỗi giờ):
 * 1. Xóa tài khoản chưa xác nhận email quá 24 giờ, để người đăng ký nhầm hoặc bỏ dở không chiếm email mãi.
 *    Các bảng con (email_code, refresh_token, user_preference) tự bị xóa theo nhờ ON DELETE CASCADE trong CSDL.
 * 2. Xóa các mã email đã hết hạn quá 1 ngày (không còn tác dụng, chỉ chiếm chỗ).
 * Chu kỳ và thời gian chờ nằm trong application.yaml (pairup.cleanup.*), đặt ngắn lại khi cần thử.
 */
@Component
public class AccountCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(AccountCleanupJob.class);

    private final UserRepository users;
    private final EmailCodeRepository codes;
    private final Duration unverifiedTtl;

    public AccountCleanupJob(UserRepository users, EmailCodeRepository codes,
                             @Value("${pairup.cleanup.unverified-account-ttl}") Duration unverifiedTtl) {
        this.users = users;
        this.codes = codes;
        this.unverifiedTtl = unverifiedTtl;
    }

    @Scheduled(fixedDelayString = "${pairup.cleanup.interval}", initialDelayString = "${pairup.cleanup.initial-delay}")
    @Transactional
    public void cleanup() {
        Instant now = Instant.now();
        int removedUsers = users.deleteUnverifiedCreatedBefore(now.minus(unverifiedTtl));
        int removedCodes = codes.deleteExpiredBefore(now.minus(Duration.ofDays(1)));
        if (removedUsers > 0 || removedCodes > 0) {
            log.info("Dọn dẹp: xóa {} tài khoản chưa xác nhận email, {} mã email hết hạn", removedUsers, removedCodes);
        }
    }
}
