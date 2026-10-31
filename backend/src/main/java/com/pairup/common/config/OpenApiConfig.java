package com.pairup.common.config;

import com.pairup.common.error.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình trang Swagger (/swagger-ui.html), cũng là TÀI LIỆU API cho người làm app Android.
 *
 * - Khai báo kiểu xác thực "Bearer JWT" để trang có nút Authorize: bấm Authorize, dán accessToken (không gõ chữ
 *   "Bearer ") thì mọi lần "Try it out" sau đó tự gửi kèm header Authorization. Mặc định MỌI API đều cần đăng nhập;
 *   các API công khai (đăng ký, đăng nhập...) tự bỏ yêu cầu này bằng @SecurityRequirements ở từng controller.
 * - Phần mô tả chung (description) hiện ở đầu trang: cách gọi API, luồng token, định dạng lỗi.
 * - Mô tả từng API nằm ngay trên từng hàm của controller (@Operation, @ApiResponse); mô tả từng trường dữ liệu nằm trong
 *   các DTO (@Schema). Khi thêm API mới nhớ viết mô tả, ApiDocsTest sẽ báo đỏ nếu thiếu.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "PairUp API", version = "0.1", description = """
                API backend của **PairUp**, ứng dụng luyện nói tiếng Anh. Tài liệu này dành cho người làm app Android.

                ## Cách gọi API
                - Địa chỉ gốc khi chạy trên máy phát triển: `http://localhost:8080`. Máy ảo Android gọi máy tính qua `http://10.0.2.2:8080`.
                - Dữ liệu gửi và nhận là JSON (`Content-Type: application/json`). Riêng tải ảnh dùng `multipart/form-data`.
                - Thời gian trả về theo chuẩn ISO-8601, giờ UTC.
                - API có biểu tượng **ổ khóa** cần header `Authorization: Bearer <accessToken>`. API không có ổ khóa là công khai.

                ## Luồng đăng nhập và token
                1. Người mới: `POST /api/auth/register`, rồi `POST /api/auth/verify-email` (nhập mã 6 số gửi qua email). Xác nhận xong là **đã đăng nhập luôn**.
                2. Người đã có tài khoản: `POST /api/auth/login`.
                3. Cả hai trả `accessToken` (sống 15 phút) và `refreshToken` (sống 30 ngày). Cất ở nơi an toàn trên máy.
                4. Mỗi lần gọi API có ổ khóa, gửi `Authorization: Bearer <accessToken>`.
                5. Khi nhận **401** hoặc token sắp hết hạn: gọi `POST /api/auth/refresh` để lấy cặp token mới và **thay cả hai token cũ**. Mỗi refreshToken chỉ dùng một lần.
                6. Nếu làm mới cũng thất bại (401): xóa token và đưa người dùng về màn Đăng nhập.
                7. Các thao tác đổi mật khẩu, đặt lại mật khẩu, đăng xuất mọi thiết bị làm **mọi token cũ mất hiệu lực ngay**.

                ## Thời gian thực (WebSocket)
                Tin đẩy từ server (ghép cặp, tin nhắn, cuộc gọi đến) đi qua WebSocket STOMP ở `ws://<máy chủ>/ws`, **không có trong Swagger**.
                Xem hướng dẫn chi tiết trong tệp `docs/websocket.md` của kho mã: cách kết nối, gửi token trong khung CONNECT, các kênh,
                mã lỗi và cách tự nối lại.

                ## Định dạng lỗi
                Mọi lỗi nghiệp vụ trả JSON `{ "code": "...", "message": "...", "details": { ... } }`. App dựa vào `code` để xử lý,
                hiện `message` (tiếng Việt) cho người dùng. Với `VALIDATION_ERROR`, `details` là bản đồ tên trường sang lý do sai để tô đỏ đúng ô nhập.

                | Mã HTTP | Ý nghĩa |
                |---|---|
                | 400 | Dữ liệu sai (`VALIDATION_ERROR`), mã xác nhận sai (`INVALID_CODE`), ảnh không hợp lệ (`INVALID_IMAGE`) |
                | 401 | Chưa đăng nhập, token hết hạn hoặc đã bị thu hồi. Khi chưa đăng nhập, nội dung trả về có thể rỗng |
                | 403 | Bị từ chối: `EMAIL_NOT_VERIFIED`, `ACCOUNT_BANNED` |
                | 404 | Không tìm thấy |
                | 409 | Xung đột, ví dụ email đã đăng ký (`EMAIL_TAKEN`) |
                | 413 | Tệp quá lớn |
                | 429 | Gọi quá nhanh (`TOO_MANY_REQUESTS`): chờ rồi thử lại, đừng thử liên tục |
                | 500 | Lỗi máy chủ |
                | 502, 503 | Dịch vụ phụ (lưu ảnh) bị lỗi hoặc chưa được bật |

                ## Dùng thử ngay trong trang này
                Gọi `POST /api/auth/login` (hoặc `verify-email`), copy `accessToken` trong kết quả, bấm **Authorize** ở góc trên bên phải,
                dán token (không gõ chữ `Bearer`). Từ đó các API có ổ khóa gọi được bằng nút **Try it out**.
                Token hết hạn sau 15 phút, khi đó đăng nhập lại và Authorize lần nữa.
                """),
        security = @SecurityRequirement(name = "bearerAuth"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP,
        scheme = "bearer", bearerFormat = "JWT")
public class OpenApiConfig {

    /**
     * Thứ tự hiện các đường dẫn trên trang Swagger: theo đúng thứ tự người làm app sẽ dùng (đăng ký, xác nhận, đăng nhập...;
     * quên mật khẩu bước 1, 2, 3). Nếu không sắp, Spring trả theo thứ tự ngẫu nhiên và trang hiện lộn xộn (ví dụ đăng nhập
     * nằm cuối). Đường dẫn mới chưa có trong danh sách này tự xuống cuối, theo thứ tự chữ cái: thêm API mới thì nhớ thêm vào đây.
     */
    private static final java.util.List<String> PATH_ORDER = java.util.List.of(
            "/api/auth/register", "/api/auth/verify-email", "/api/auth/resend-verification",
            "/api/auth/login", "/api/auth/refresh", "/api/auth/logout", "/api/auth/logout-all",
            "/api/auth/forgot-password", "/api/auth/verify-reset-code", "/api/auth/reset-password",
            "/api/users/me", "/api/users/me/avatar", "/api/users/me/password",
            "/api/users/me/sessions", "/api/users/me/sessions/{familyId}",
            "/api/notifications/register-token", "/api/notifications/unregister-token", "/api/users/me/settings",
            "/api/conversations", "/api/conversations/{conversationId}/messages",
            "/api/conversations/{conversationId}/read", "/api/conversations/{conversationId}/block",
            "/api/conversations/{conversationId}/unblock",
            "/api/conversations/{conversationId}/friend-request", "/api/conversations/{conversationId}/friend-request/accept",
            "/api/conversations/{conversationId}/friend-request/decline", "/api/conversations/{conversationId}/friend",
            "/api/conversations/{conversationId}/call", "/api/calls/{callId}", "/api/calls/{callId}/accept",
            "/api/calls/{callId}/reject", "/api/calls/{callId}/end",
            "/api/notifications", "/api/notifications/read-all", "/api/notifications/{id}/read",
            "/api/match/join", "/api/match/leave", "/api/match/current", "/api/match/sessions/{sessionId}/next",
            "/api/match/sessions/{sessionId}/end", "/api/match/sessions/{sessionId}/status", "/api/match/sessions/{sessionId}/rating",
            "/api/match/preferences", "/api/topics", "/api/reports",
            "/api/goals/today", "/api/dev/practice");

    private static int orderOf(String path) {
        int i = PATH_ORDER.indexOf(path);
        return i >= 0 ? i : PATH_ORDER.size();
    }

    /**
     * Gắn định dạng lỗi ({@link ErrorResponse}) vào MỌI phản hồi 4xx và 5xx đã khai báo, để trang Swagger hiện sẵn
     * hình dạng JSON lỗi dưới mỗi mã lỗi mà không phải khai báo lặp ở từng API. Cũng đăng ký schema ErrorResponse
     * vào danh sách schema chung.
     */
    @Bean
    @SuppressWarnings({"rawtypes", "unchecked"})
    public OpenApiCustomizer errorResponseSchema() {
        return openApi -> {
            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            Map<String, Schema> schemas = ModelConverters.getInstance().readAll(ErrorResponse.class);
            schemas.forEach((name, schema) -> openApi.getComponents().addSchemas(name, schema));

            Content errorContent = new Content().addMediaType("application/json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse")));
            if (openApi.getPaths() == null) {
                return;
            }
            // Sắp lại các đường dẫn theo thứ tự dùng (xem PATH_ORDER)
            io.swagger.v3.oas.models.Paths sorted = new io.swagger.v3.oas.models.Paths();
            openApi.getPaths().entrySet().stream()
                    .sorted(java.util.Comparator
                            .<Map.Entry<String, io.swagger.v3.oas.models.PathItem>>comparingInt(e -> orderOf(e.getKey()))
                            .thenComparing(Map.Entry::getKey))
                    .forEach(e -> sorted.addPathItem(e.getKey(), e.getValue()));
            openApi.setPaths(sorted);

            openApi.getPaths().values().forEach(pathItem -> pathItem.readOperations().forEach(operation -> {
                if (operation.getResponses() == null) {
                    return;
                }
                operation.getResponses().forEach((code, response) -> {
                    boolean isError = code.length() == 3 && (code.startsWith("4") || code.startsWith("5"));
                    if (isError && response.getContent() == null) {
                        response.setContent(errorContent);
                    }
                });
            }));
        };
    }
}
