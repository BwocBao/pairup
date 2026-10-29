package com.pairup.progress.entity;

import java.io.Serializable;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Khóa chính ghép (người dùng, ngày) của bảng daily_activity. JPA cần lớp riêng cho khóa chính gồm hai cột. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class DailyActivityId implements Serializable {
    private Long userId;
    private LocalDate activityDate;
}
