package com.pairup.auth.service;

import com.pairup.auth.dto.SessionResponse;
import com.pairup.auth.entity.RefreshToken;
import com.pairup.auth.repository.RefreshTokenRepository;
import com.pairup.common.error.ApiException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Quản lý "thiết bị đang đăng nhập" của một người. Mỗi lần đăng nhập tạo một họ (familyId) = một thiết bị;
 * danh sách thiết bị chính là danh sách các họ còn token dùng được.
 */
@Service
public class SessionService {

    private final RefreshTokenRepository tokens;
    private final RefreshTokenService refreshTokens;

    public SessionService(RefreshTokenRepository tokens, RefreshTokenService refreshTokens) {
        this.tokens = tokens;
        this.refreshTokens = refreshTokens;
    }

    /**
     * DANH SÁCH THIẾT BỊ. Các bước:
     * 1. Lấy mọi refresh token còn dùng được của người này, MỚI NHẤT TRƯỚC.
     * 2. Gộp theo họ: mỗi thiết bị chỉ giữ token mới nhất. (Cần gộp vì trong vùng ân hạn, một họ có thể có hai
     *    token còn dùng cùng lúc, nếu không gộp thì một thiết bị hiện thành hai dòng.)
     *    Danh sách đã sắp mới nhất trước và toMap giữ phần tử ĐẦU TIÊN, nên giữ được token mới nhất.
     * 3. Đánh dấu current = true cho họ trùng với họ trong access token đang gọi API.
     * 4. Thời gian "hoạt động lần cuối" lấy từ lúc token mới nhất được cấp (lần đăng nhập hoặc làm mới gần nhất).
     */
    /**
     * Lấy danh sách thiết bị đang hoạt động (Mỗi thiết bị = 1 familyId).
     *
     * TẠI SAO PHẢI DÙNG `toMap` ĐỂ GỘP MÀ KHÔNG TRẢ VỀ LUÔN? (Xử lý "Bóng ma vùng ân hạn")
     * - Kịch bản thực tế: Khách hàng bị lag mạng. Server đã cấp Token 2 nhưng khách không nhận được.
     *   Khách tự động gọi lại Token 1. Server châm chước (Grace Period) cấp tiếp Token 3.
     * - Hậu quả: Dưới Database lúc này đang có tới HAI token hợp lệ (used_at = null) của CÙNG MỘT thiết bị.
     * - Nếu không gộp: Lên Frontend sẽ in ra màn hình 2 dòng "iPhone 14" đang đăng nhập -> Gây hoang mang.
     *
     * CÁCH CODE GIẢI QUYẾT:
     * 1. Query DB lấy hết token chưa dùng, BẮT BUỘC SẮP XẾP MỚI NHẤT LÊN ĐẦU (OrderByCreatedAtDesc).
     * 2. Đưa qua stream().toMap() để gom nhóm theo familyId.
     * 3. Chìa khóa nằm ở lệnh `(first, second) -> first`: Nếu 1 thiết bị có 2 token, nó luôn ưu tiên
     *    giữ lại cái `first` (do ta đã sắp xếp giảm dần, nên `first` chính là Token 3 sinh ra sau cùng).
     *    Cái Token 2 thất lạc mồ côi sẽ bị gạt bỏ khỏi danh sách hiển thị.
     */
    public List<SessionResponse> list(Long userId, UUID currentFamilyId) {
        List<RefreshToken> live = tokens
                .findByUserIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(userId, Instant.now());

        Map<UUID, RefreshToken> latestPerFamily = live.stream().collect(Collectors.toMap(
                RefreshToken::getFamilyId, t -> t, (first, second) -> first, LinkedHashMap::new));

        return latestPerFamily.values().stream()
                .map(t -> new SessionResponse(t.getFamilyId(), t.getDeviceName(), t.getCreatedAt(),
                        t.getFamilyId().equals(currentFamilyId)))
                .toList();
    }

    /**
     * ĐĂNG XUẤT MỘT THIẾT BỊ (kể cả thiết bị đang dùng). Các bước:
     * 1. Kiểm tra họ này THUỘC người đang gọi. Không thuộc (hoặc không tồn tại) thì trả 404 như nhau, để người
     *    ngoài không dò được familyId của người khác có tồn tại hay không.
     * 2. Thu hồi họ (CSDL + Redis): refresh token hết dùng được và access token đang cầm bị chặn ngay.
     * Kiểm tra quyền sở hữu là BẮT BUỘC: familyId do client gửi lên, không tin được.
     */
    public void revoke(Long userId, UUID familyId) {
        if (!tokens.existsByUserIdAndFamilyId(userId, familyId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy thiết bị");
        }
        refreshTokens.revokeFamily(familyId);
    }
}
