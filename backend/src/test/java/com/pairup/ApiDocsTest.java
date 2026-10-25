package com.pairup;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tài liệu Swagger (/v3/api-docs) là thứ người làm app Android đọc để biết cách dùng API. Test này giữ cho tài liệu
 * không bị bỏ sót: API nào thiếu mô tả, trường dữ liệu nào thiếu giải thích, hay API công khai nào lỡ hiện ổ khóa đều làm test đỏ.
 */
class ApiDocsTest extends IntegrationTest {

    /** Các API công khai (không cần đăng nhập). Phải khớp SecurityConfig. */
    private static final List<String> PUBLIC_POST_PATHS = List.of(
            "/api/auth/register", "/api/auth/login", "/api/auth/refresh",
            "/api/auth/verify-email", "/api/auth/resend-verification",
            "/api/auth/forgot-password", "/api/auth/verify-reset-code", "/api/auth/reset-password");

    private Api.Resp docs;

    @BeforeEach
    void loadDocs() {
        docs = api.get("/v3/api-docs");
        assertThat(docs.status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Phần giới thiệu chung ở đầu trang hướng dẫn cách gọi, luồng token và định dạng lỗi")
    void overviewExplainsTokensAndErrors() {
        String description = docs.at("$.info.description");

        assertThat(description).contains("Authorization: Bearer", "/api/auth/refresh", "VALIDATION_ERROR",
                "TOO_MANY_REQUESTS", "10.0.2.2", "Authorize");
    }

    @Test
    @DisplayName("Mọi API đều có tóm tắt, mô tả cách dùng, thuộc một nhóm đánh số, và khai báo kết quả thành công")
    void everyOperationIsDocumented() {
        List<Map<String, Object>> operations = docs.at("$.paths.*.*");

        assertThat(operations).hasSizeGreaterThanOrEqualTo(19);
        for (Map<String, Object> op : operations) {
            String id = String.valueOf(op.get("operationId"));
            assertThat((String) op.get("summary")).as("tóm tắt của %s", id).isNotBlank();
            assertThat((String) op.get("description")).as("mô tả của %s", id).hasSizeGreaterThan(80);
            @SuppressWarnings("unchecked")
            List<String> tags = (List<String>) op.get("tags");
            assertThat(tags).as("nhóm của %s", id).isNotEmpty();
            assertThat(tags.get(0)).as("tên nhóm của %s phải bắt đầu bằng số thứ tự", id).matches("\\d\\. .+");
            @SuppressWarnings("unchecked")
            Map<String, Object> responses = (Map<String, Object>) op.get("responses");
            assertThat(responses.keySet()).as("kết quả khai báo của %s", id).anyMatch(code -> code.startsWith("2"));
            assertThat(responses.keySet()).as("lỗi khai báo của %s", id).anyMatch(code -> code.startsWith("4"));
        }
    }

    @Test
    @DisplayName("API công khai không hiện ổ khóa, mọi API còn lại yêu cầu Bearer token")
    void securityMarkers() {
        assertThat(docs.<List<Object>>at("$.security")).as("mặc định cần đăng nhập").isNotEmpty();

        for (String path : PUBLIC_POST_PATHS) {
            List<Object> security = docs.at("$.paths['" + path + "'].post.security");
            assertThat(security).as("%s phải công khai (security rỗng)", path).isEmpty();
        }
        for (String protectedGet : new String[] {"/api/users/me", "/api/users/me/settings", "/api/users/me/sessions"}) {
            assertThat(docs.has("$.paths['" + protectedGet + "'].get.security"))
                    .as("%s không được bỏ yêu cầu đăng nhập", protectedGet).isFalse();
        }
        assertThat(docs.has("$.paths['/api/auth/logout'].post.security")).isFalse();
        assertThat(docs.has("$.paths['/api/users/me/avatar'].post.security")).isFalse();
    }

    @Test
    @DisplayName("Mọi mã lỗi 4xx/5xx đều hiện sẵn hình dạng JSON lỗi {code, message, details}")
    void errorResponsesReferenceErrorSchema() {
        Map<String, Map<String, Object>> byPath = docs.at("$.paths");
        int checked = 0;
        for (var path : byPath.entrySet()) {
            for (var opEntry : path.getValue().entrySet()) {
                @SuppressWarnings("unchecked")
                Map<String, Map<String, Object>> responses =
                        (Map<String, Map<String, Object>>) ((Map<String, Object>) opEntry.getValue()).get("responses");
                for (var response : responses.entrySet()) {
                    String code = response.getKey();
                    if (code.startsWith("4") || code.startsWith("5")) {
                        assertThat(response.getValue().get("content"))
                                .as("%s %s mã %s phải có nội dung lỗi", opEntry.getKey(), path.getKey(), code)
                                .isNotNull();
                        checked++;
                    }
                }
            }
        }
        assertThat(checked).isGreaterThan(40);
        assertThat(docs.has("$.components.schemas.ErrorResponse.properties.code")).isTrue();
        assertThat(docs.has("$.components.schemas.ErrorResponse.properties.details")).isTrue();
    }

    @Test
    @DisplayName("Mọi trường của mọi dữ liệu gửi và nhận đều có giải thích")
    void everySchemaPropertyHasDescription() {
        Map<String, Map<String, Object>> schemas = docs.at("$.components.schemas");

        assertThat(schemas.keySet()).contains("RegisterRequest", "AuthResponse", "UserResponse", "SettingsResponse",
                "UpdateSettingsRequest", "ErrorResponse");
        for (var schema : schemas.entrySet()) {
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> properties = (Map<String, Map<String, Object>>) schema.getValue().get("properties");
            if (properties == null) {
                continue;
            }
            for (var property : properties.entrySet()) {
                assertThat((String) property.getValue().get("description"))
                        .as("trường %s.%s", schema.getKey(), property.getKey()).isNotBlank();
            }
        }
    }

    @Test
    @DisplayName("Các API hiện theo thứ tự dùng: đăng ký, xác nhận, đăng nhập, làm mới, đăng xuất; quên mật khẩu bước 1, 2, 3")
    void pathsAreInUsageOrder() {
        Map<String, Object> paths = docs.at("$.paths");
        List<String> order = List.copyOf(paths.keySet());

        assertThat(order.indexOf("/api/auth/register")).isLessThan(order.indexOf("/api/auth/verify-email"));
        assertThat(order.indexOf("/api/auth/verify-email")).isLessThan(order.indexOf("/api/auth/login"));
        assertThat(order.indexOf("/api/auth/login")).isLessThan(order.indexOf("/api/auth/refresh"));
        assertThat(order.indexOf("/api/auth/refresh")).isLessThan(order.indexOf("/api/auth/logout"));
        assertThat(order.indexOf("/api/auth/forgot-password"))
                .isLessThan(order.indexOf("/api/auth/verify-reset-code"))
                .isLessThan(order.indexOf("/api/auth/reset-password"));
    }

    @Test
    @DisplayName("Các ví dụ nhập liệu hiện đúng: email, trình độ, giờ nhắc")
    void examplesArePresent() {
        assertThat(docs.<String>at("$.components.schemas.RegisterRequest.properties.email.example")).contains("@");
        assertThat(docs.<List<String>>at("$.components.schemas.RegisterRequest.properties.level.enum"))
                .containsExactly("A1", "B1", "C1");
        assertThat(docs.<String>at("$.components.schemas.UpdateSettingsRequest.properties.reminderTime.example"))
                .isEqualTo("20:00");
    }
}
