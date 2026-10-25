package com.pairup.user.repository;

import com.pairup.user.entity.UserPreference;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy cập bảng user_preference. Khóa chính là userId (Long) nên findById(userId) tìm cài đặt của một người. */
public interface UserPreferenceRepository extends JpaRepository<UserPreference, Long> {
}
