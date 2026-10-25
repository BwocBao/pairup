package com.pairup.auth.controller;

import com.pairup.auth.dto.SessionResponse;
import com.pairup.auth.service.SessionService;
import com.pairup.common.security.AuthPrincipal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API về các thiết bị đang đăng nhập của chính người dùng. Cần đăng nhập. */
@RestController
@RequestMapping("/api/users/me/sessions")
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    /**
     * DANH SÁCH THIẾT BỊ ĐANG ĐĂNG NHẬP (màn "Thiết bị đăng nhập"). Luồng:
     * 1. Lấy userId và họ (familyId) của thiết bị đang gọi từ token.
     * 2. SessionService gom các họ còn token dùng được của người này (mỗi họ là một thiết bị).
     * 3. Thiết bị nào trùng họ với token đang gọi được đánh dấu current = true ("Thiết bị này").
     */
    @GetMapping
    public List<SessionResponse> sessions(@AuthenticationPrincipal AuthPrincipal principal) {
        return sessionService.list(principal.userId(), principal.familyId());
    }

    /**
     * ĐĂNG XUẤT MỘT THIẾT BỊ (nút "Đăng xuất" cạnh mỗi thiết bị). Luồng:
     * 1. familyId lấy từ đường dẫn (do client gửi, KHÔNG tin được).
     * 2. SessionService kiểm tra họ này thuộc về chính người đang gọi, không thuộc thì 404.
     * 3. Thu hồi họ: refresh token hết dùng được, access token của thiết bị đó bị chặn NGAY (Redis).
     *    Xóa chính thiết bị đang dùng cũng được, tương đương đăng xuất.
     * 4. Trả 204 (không nội dung). familyId không đúng dạng UUID thì 400.
     */
    @DeleteMapping("/{familyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSession(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID familyId) {
        sessionService.revoke(principal.userId(), familyId);
    }
}
