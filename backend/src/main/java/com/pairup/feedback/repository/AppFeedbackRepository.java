package com.pairup.feedback.repository;

import com.pairup.feedback.entity.AppFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

/** Bảng app_feedback. */
public interface AppFeedbackRepository extends JpaRepository<AppFeedback, Long> {
}
