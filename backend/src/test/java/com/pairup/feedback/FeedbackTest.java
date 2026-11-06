package com.pairup.feedback;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Góp ý và báo lỗi: POST /api/feedback. */
class FeedbackTest extends IntegrationTest {

    private Api.Resp send(Account a, String body) {
        return api.post("/api/feedback", body, a.accessToken());
    }

    private int rows() {
        return jdbc.queryForObject("select count(*) from app_feedback", Integer.class);
    }

    @Test
    @DisplayName("Báo lỗi: 201 kèm mã, ghi đúng loại, khu vực, người gửi; nội dung bị cắt khoảng trắng hai đầu")
    void bugReportIsStored() {
        var a = newVerifiedAccount();

        var r = send(a, Json.of("type", "BUG", "areas", List.of("CALL", "NOTIFICATION"), "content", "  Cuoc goi bi mat tieng  "));

        assertThat(r.status()).isEqualTo(201);
        long id = r.<Number>at("$.id").longValue();
        var row = jdbc.queryForMap("select user_id, type, array_to_string(areas, ',') as areas, rating, content, screenshot_url from app_feedback where id = ?", id);
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(row.get("type")).isEqualTo("BUG");
        assertThat(row.get("areas")).isEqualTo("CALL,NOTIFICATION");
        assertThat(row.get("rating")).isNull();
        assertThat(row.get("content")).isEqualTo("Cuoc goi bi mat tieng");
        assertThat(row.get("screenshot_url")).isNull();
    }

    @Test
    @DisplayName("Góp ý kèm số sao, không chọn khu vực: ghi rating và danh sách khu vực rỗng")
    void suggestionWithRating() {
        var a = newVerifiedAccount();

        var r = send(a, Json.of("type", "SUGGESTION", "rating", 4, "content", "Rat thich ung dung"));

        assertThat(r.status()).isEqualTo(201);
        var row = jdbc.queryForMap("select type, rating, array_length(areas, 1) as n from app_feedback where id = ?", r.<Number>at("$.id").longValue());
        assertThat(row.get("type")).isEqualTo("SUGGESTION");
        assertThat(((Number) row.get("rating")).intValue()).isEqualTo(4);
        assertThat(row.get("n")).as("mảng rỗng").isNull();
    }

    @Test
    @DisplayName("Nội dung đúng 2000 ký tự được nhận")
    void maxContentAccepted() {
        var a = newVerifiedAccount();

        assertThat(send(a, Json.of("type", "SUGGESTION", "content", "x".repeat(2000))).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Dữ liệu sai thì 400 VALIDATION_ERROR và không ghi gì: thiếu hoặc sai type, khu vực lạ hoặc trùng, sao ngoài 1 đến 5, nội dung rỗng hoặc quá 2000")
    void invalidRequests() {
        var a = newVerifiedAccount();
        String[] bad = {
                Json.of("content", "Thieu type"),
                Json.of("type", "COMPLAINT", "content", "Sai type"),
                Json.of("type", "BUG", "areas", List.of("PAYMENT"), "content", "Khu vuc la"),
                Json.of("type", "BUG", "areas", List.of("CALL", "CALL"), "content", "Khu vuc trung"),
                Json.of("type", "SUGGESTION", "rating", 0, "content", "Sao thap"),
                Json.of("type", "SUGGESTION", "rating", 6, "content", "Sao cao"),
                Json.of("type", "BUG"),
                Json.of("type", "BUG", "content", "   "),
                Json.of("type", "BUG", "content", "x".repeat(2001)),
        };
        for (String body : bad) {
            var r = send(a, body);
            assertThat(r.status()).as(body.length() > 120 ? "nội dung dài" : body).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(rows()).isZero();
    }

    @Test
    @DisplayName("Mỗi người tối đa 5 lần mỗi giờ: lần thứ sáu bị 429, người khác không bị ảnh hưởng")
    void rateLimited() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        for (int i = 0; i < 5; i++) {
            assertThat(send(a, Json.of("type", "SUGGESTION", "content", "Gop y so " + i)).status()).isEqualTo(201);
        }

        var sixth = send(a, Json.of("type", "SUGGESTION", "content", "Gop y thu sau"));

        assertThat(sixth.status()).isEqualTo(429);
        assertThat(sixth.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(rows()).isEqualTo(5);
        assertThat(send(b, Json.of("type", "SUGGESTION", "content", "Nguoi khac")).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Chưa đăng nhập thì 401 và không ghi gì")
    void requiresLogin() {
        var r = api.post("/api/feedback", Json.of("type", "BUG", "content", "Khong dang nhap"));

        assertThat(r.status()).isEqualTo(401);
        assertThat(rows()).isZero();
    }
}
