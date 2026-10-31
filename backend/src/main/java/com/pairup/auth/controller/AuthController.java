package com.pairup.auth.controller;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.LoginRequest;
import com.pairup.auth.dto.RefreshRequest;
import com.pairup.auth.dto.RegisterRequest;
import com.pairup.auth.dto.RegisterResponse;
import com.pairup.auth.service.AuthService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 *
 * Đường dẫn               Cần đăng nhập?           Mô tả
 * POST /api/auth/register   không            tạo tài khoản (chưa xác nhận email), gửi mã 6 số
 * POST /api/auth/login      không            đổi email + mật khẩu lấy access token và refresh token
 * POST /api/auth/refresh    không            đổi refresh token cũ lấy cặp token mới (xoay vòng)
 * POST /api/auth/logout      có              đăng xuất thiết bị đang dùng
 * POST /api/auth/logout-all  có              đăng xuất mọi thiết bị (keepCurrent=true: mọi thiết bị KHÁC, giữ máy đang cầm)
 *
 * Đường nào "không cần đăng nhập" đã được mở trong SecurityConfig (permitAll).
 */
@Tag(name = "1. Đăng ký và đăng nhập",
        description = "Tạo tài khoản, đăng nhập, giữ phiên bằng refresh token, đăng xuất. Đây là nhóm API đầu tiên app dùng.")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * ĐĂNG KÝ. Luồng:
     * 1. Spring đọc JSON thành RegisterRequest và chạy các kiểm tra (@NotBlank, @Email, @Pattern...).
     *    Sai thì ném MethodArgumentNotValidException, GlobalExceptionHandler trả 400 kèm "details".
     * 2. AuthService.register: chuẩn hóa email, kiểm tra trùng, kiểm tra mục tiêu/số phút, băm mật khẩu bằng
     *    BCrypt, lưu tài khoản ở trạng thái CHƯA xác nhận email, cấp mã 6 số và gửi email.
     * 3. Trả 201 và RegisterResponse (email, thời hạn mã, thời gian chờ gửi lại). CHƯA có token: app chuyển
     *    sang màn nhập mã, gọi POST /api/auth/verify-email để xác nhận và vào app (xem EmailVerificationController).
     * Lỗi có thể gặp: 400 (dữ liệu sai), 409 EMAIL_TAKEN (email đã thuộc tài khoản đã xác nhận), 429 (đăng ký
     * quá nhanh từ một IP, hoặc xin mã quá dày cho một email).
     * Địa chỉ IP (http.getRemoteAddr) được truyền xuống để AuthService giới hạn tần suất theo IP.
     */
    @Operation(summary = "Đăng ký tài khoản mới", description = """
            **Khi nào gọi:** người dùng bấm Đăng ký ở màn Đăng ký, sau khi đã chọn trình độ và mục tiêu.

            **Gửi:** `email`, `password` (8 đến 72 ký tự, có chữ hoa, chữ thường và chữ số), `displayName` (tối đa 50 ký tự),
            `level` (chỉ nhận `A1`, `B1` hoặc `C1`). Tùy chọn: `goals` (chọn trong `DAILY`, `TRAVEL`, `WORK`, `EXAM`, `FUN`),
            `dailyGoalMinutes` (chỉ nhận `5`, `10`, `15`, `30`; không gửi thì mặc định `10`).

            **Nhận:** `201` kèm `verificationRequired = true`. **Chưa có token**: tài khoản đang chờ xác nhận email.

            **App làm tiếp:** chuyển sang màn nhập mã 6 số và giữ lại `email`. Dùng `resendAfterSeconds` để đếm ngược cho nút
            Gửi lại mã (ví dụ Gửi lại mã sau 00:45). Server đã gửi mã 6 số tới email (mã sống `codeExpiresInSeconds` giây).
            Sau đó gọi `POST /api/auth/verify-email`.

            **Lưu ý:** email viết hoa hay thường đều tính là một. Đăng ký lại bằng email đang chờ xác nhận sẽ ghi đè dữ liệu chờ
            đó. Tài khoản chưa xác nhận sau 24 giờ sẽ bị xóa.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "201", description = "Đã tạo tài khoản, đang chờ xác nhận email. Chưa có token.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: dữ liệu sai. Xem `details` để biết ô nào sai.")
    @ApiResponse(responseCode = "409", description = "`EMAIL_TAKEN`: email đã thuộc một tài khoản đã xác nhận.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: đăng ký quá nhiều từ một mạng (5 lần mỗi giờ) hoặc xin mã quá dày cho một email.")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        return authService.register(request, http.getRemoteAddr());
    }

    /**
     * ĐĂNG NHẬP. Luồng:
     * 1. Spring đọc JSON thành LoginRequest (email, password, deviceName tùy chọn) và kiểm tra không rỗng.
     * 2. AuthService.login: tìm user, so mật khẩu bằng BCrypt, kiểm tra tài khoản có bị khóa và email đã xác nhận chưa.
     * 3. Đúng thì tạo một "họ" mới (một thiết bị), cấp refresh token đầu tiên và access token JWT.
     * 4. Trả 200 và AuthResponse {accessToken, expiresIn, refreshToken, user}.
     *    App lưu cả hai token; mỗi lần gọi API cần đăng nhập thì gửi header "Authorization: Bearer <accessToken>".
     * Lỗi có thể gặp: 401 INVALID_CREDENTIALS (sai email hoặc mật khẩu, cùng một thông báo), 403 ACCOUNT_BANNED,
     * 403 EMAIL_NOT_VERIFIED (app chuyển sang màn nhập mã xác nhận), 429 (thử đăng nhập quá nhiều lần trong
     * 15 phút, tính theo IP và theo email).
     */
    @Operation(summary = "Đăng nhập", description = """
            **Khi nào gọi:** màn Đăng nhập.

            **Gửi:** `email`, `password`. Tùy chọn `deviceName` (tên máy, ví dụ `Oppo Reno 15`) để hiện ở màn Thiết bị đăng nhập.

            **Nhận:** `accessToken` (sống `expiresIn` = 900 giây), `refreshToken` (sống 30 ngày) và `user`.

            **App làm tiếp:** cất cả hai token ở nơi an toàn (ví dụ EncryptedSharedPreferences). Mọi API có ổ khóa phải gửi header
            `Authorization: Bearer <accessToken>`. Khi `accessToken` hết hạn hoặc gặp 401 thì gọi `POST /api/auth/refresh`.

            **Hai lỗi 403 cần xử lý riêng:** `EMAIL_NOT_VERIFIED` thì đưa người dùng sang màn nhập mã xác nhận email (có nút Gửi lại mã);
            `ACCOUNT_BANNED` thì báo tài khoản đã bị khóa.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Đăng nhập thành công, trả token và hồ sơ.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: thiếu email hoặc mật khẩu.")
    @ApiResponse(responseCode = "401", description = "`INVALID_CREDENTIALS`: sai email hoặc mật khẩu. Cố ý dùng chung một thông báo cho cả hai trường hợp.")
    @ApiResponse(responseCode = "403", description = "`EMAIL_NOT_VERIFIED` (chưa xác nhận email) hoặc `ACCOUNT_BANNED` (tài khoản bị khóa).")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: thử quá nhiều (10 lần mỗi 15 phút cho một email, 30 lần cho một mạng). Lúc này cả mật khẩu đúng cũng bị từ chối, hãy bảo người dùng chờ rồi thử lại.")
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, http.getRemoteAddr());
    }

    /**
     * LÀM MỚI TOKEN. App gọi khi access token (15 phút) hết hạn. Luồng:
     * 1. App gửi refreshToken (chuỗi gốc nhận được lúc login hoặc lần refresh trước).
     * 2. AuthService.refresh gọi RefreshTokenService.rotate: băm token, tìm trong CSDL, kiểm tra
     *    còn hạn/chưa thu hồi/không bị dùng lại, rồi cấp refresh token MỚI cùng "họ".
     * 3. Trả AuthResponse gồm access token mới + refresh token mới. App PHẢI thay token cũ bằng token mới.
     * Lỗi có thể gặp: 401 INVALID_REFRESH, 401 REFRESH_REUSED (phát hiện dùng lại, cả họ bị thu hồi),
     * 403 ACCOUNT_BANNED, 429 (làm mới quá nhiều lần mỗi phút từ một IP).
     */
    @Operation(summary = "Làm mới token (giữ phiên đăng nhập)", description = """
            **Khi nào gọi:** khi `accessToken` hết hạn (khoảng 15 phút) hoặc một API trả 401 trong lúc app còn `refreshToken`.
            Nên làm trong Interceptor/Authenticator của OkHttp để tự động thử lại yêu cầu vừa bị 401.

            **Gửi:** `refreshToken` đang lưu trên máy.

            **Nhận:** cặp token MỚI. **Bắt buộc thay cả hai token cũ bằng token mới**: `refreshToken` cũ chỉ dùng được một lần
            (có ân hạn 10 giây cho trường hợp mạng chậm làm app gửi trùng).

            **Đừng làm:** gọi làm mới song song nhiều lần với cùng một token (hãy gom thành một lần, các yêu cầu còn lại chờ kết quả).
            Dùng lại token cũ sau ân hạn bị coi là token bị đánh cắp và **cả thiết bị bị đăng xuất**.

            **Khi nhận 401 (`INVALID_REFRESH` hoặc `REFRESH_REUSED`):** xóa token đã lưu và đưa người dùng về màn Đăng nhập.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Trả cặp token mới, thay thế token cũ.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: thiếu `refreshToken`.")
    @ApiResponse(responseCode = "401", description = "`INVALID_REFRESH` (token sai, hết hạn hoặc đã bị thu hồi) hoặc `REFRESH_REUSED` (token cũ bị dùng lại, cả thiết bị bị đăng xuất). Về màn Đăng nhập.")
    @ApiResponse(responseCode = "403", description = "`ACCOUNT_BANNED`: tài khoản đã bị khóa.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: quá 60 lần mỗi phút từ một mạng.")
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return authService.refresh(request, http.getRemoteAddr());
    }

    /**
     * ĐĂNG XUẤT THIẾT BỊ NÀY. Cần Authorization: Bearer (JwtAuthFilter đọc token, đặt AuthPrincipal
     * vào đây qua @AuthenticationPrincipal). Luồng: lấy "họ" (familyId) từ access token, thu hồi toàn
     * bộ refresh token của họ đó (CSDL) và ghi họ vào danh sách đen Redis, nên chính access token này cũng
     * bị từ chối ngay ở yêu cầu sau. Thiết bị khác của cùng người KHÔNG bị ảnh hưởng. Trả 204 (không nội dung).
     */
    @Operation(summary = "Đăng xuất thiết bị này", description = """
            **Khi nào gọi:** nút Đăng xuất. Cần `Authorization: Bearer <accessToken>`, không cần gửi nội dung gì.

            **Kết quả:** `204`. Token của thiết bị này (cả `accessToken` lẫn `refreshToken`) vô hiệu ngay lập tức.
            Các thiết bị khác của cùng người không bị ảnh hưởng.

            **App làm tiếp:** xóa token đã lưu và về màn Đăng nhập. Nên xóa token trên máy cả khi gọi API này bị lỗi mạng.
            """)
    @ApiResponse(responseCode = "204", description = "Đã đăng xuất thiết bị này.")
    @ApiResponse(responseCode = "401", description = "Token sai hoặc đã bị thu hồi (coi như đã đăng xuất rồi).")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal AuthPrincipal principal) {
        authService.logout(principal);
    }

    /**
     * ĐĂNG XUẤT MỌI THIẾT BỊ (hoặc mọi thiết bị KHÁC). Luồng: lấy userId (và thiết bị đang gọi) từ access token (KHÔNG lấy từ dữ liệu
     * client gửi lên, để không ai đăng xuất hộ người khác).
     *  - keepCurrent = false (mặc định): thu hồi mọi refresh token của người đó (CSDL) và ghi mốc thời gian vào Redis để mọi access token
     *    cấp trước giờ này (ở mọi thiết bị, kể cả thiết bị đang gọi) bị từ chối ngay.
     *  - keepCurrent = true: thu hồi từng thiết bị khác như "đăng xuất một thiết bị", giữ nguyên thiết bị đang gọi.
     */
    @Operation(summary = "Đăng xuất mọi thiết bị (hoặc mọi thiết bị khác)", description = """
            **Khi nào gọi:**
            - Không truyền `keepCurrent` (hoặc `false`): nút "Đăng xuất khỏi mọi thiết bị" **kể cả máy đang cầm**.
            - `keepCurrent=true`: nút "Đăng xuất khỏi tất cả các thiết bị" trong màn **Thiết bị đăng nhập**, chỉ đá các máy **khác**, máy đang cầm ở lại.

            Cần `Authorization: Bearer <accessToken>`.

            **Kết quả:** `204`.
            - Mặc định: mọi token của người này, ở mọi thiết bị kể cả thiết bị đang gọi, vô hiệu ngay lập tức. App xóa token và về màn Đăng nhập. Đăng nhập lại sau đó dùng bình thường.
            - `keepCurrent=true`: mọi thiết bị khác bị đăng xuất ngay (token vô hiệu, WebSocket bị đóng); thiết bị đang gọi **giữ nguyên** token, không phải làm gì thêm.
              Không có thiết bị khác thì không làm gì và vẫn trả `204`; gọi lặp lại vô hại.
            """)
    @ApiResponse(responseCode = "204", description = "Đã đăng xuất (mọi thiết bị, hoặc mọi thiết bị khác khi `keepCurrent=true`).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `keepCurrent` không phải `true` hoặc `false`.")
    @ApiResponse(responseCode = "401", description = "Token sai hoặc đã bị thu hồi.")
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@AuthenticationPrincipal AuthPrincipal principal,
                          @Parameter(description = "true: chỉ đăng xuất các thiết bị KHÁC, giữ máy đang gọi. Mặc định false (đăng xuất tất cả, kể cả máy đang gọi).",
                                  example = "true")
                          @RequestParam(defaultValue = "false") boolean keepCurrent) {
        if (keepCurrent) {
            authService.logoutOthers(principal);
        } else {
            authService.logoutAll(principal.userId());
        }
    }
}