package com.pairup;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Kiểm tra nền: app khởi động được với PostgreSQL và Redis thật, các migration đã chạy, tài liệu API mở được. */
class ApplicationSmokeTest extends IntegrationTest {

    @Test
    @DisplayName("Ứng dụng khởi động, /actuator/health báo UP (cả CSDL và Redis)")
    void healthIsUp() {
        var r = api.get("/actuator/health");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("UP");
    }

    @Test
    @DisplayName("Flyway đã chạy đủ 28 migration V1 đến V28, tất cả thành công")
    void migrationsApplied() {
        var versions = jdbc.queryForList(
                "select version from flyway_schema_history where success order by installed_rank", String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25", "26", "27", "28");
    }

    @Test
    @DisplayName("Swagger (/v3/api-docs) mở được không cần đăng nhập")
    void apiDocsOpen() {
        assertThat(api.get("/v3/api-docs").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Sau khi dọn, không còn dữ liệu sót từ test trước")
    void startsClean() {
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
        assertThat(redis.keys("*")).isEmpty();
        assertThat(mail.total()).isZero();
    }
}
