package com.pairup.chat.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Khóa chính ghép (người chặn, người bị chặn) của bảng blocked_user. JPA cần lớp riêng cho khóa chính gồm hai cột. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class BlockedUserId implements Serializable {

    private Long blockerId;
    private Long blockedId;
}
