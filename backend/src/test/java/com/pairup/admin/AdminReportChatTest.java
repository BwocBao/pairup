package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.AdminTestBase;
import com.pairup.support.Json;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Admin đọc đoạn chat của báo cáo khi người gửi đã SỬA, THU HỒI tin hoặc gửi ẢNH. Chạy qua đúng đường thật của app (gửi, sửa, thu hồi, báo cáo bằng API), vì ý nghĩa
 * của việc giữ lại bằng chứng nằm ở thứ tự các bước: thu hồi TRƯỚC hay SAU khi bị báo cáo.
 */
class AdminReportChatTest extends AdminTestBase {

    private long send(Account who, long conv, String clientMsgId, String content) {
        // gửi bằng REST ảnh không có cho tin chữ, nên chèn SQL như các test khác rồi sửa bằng API thật
        return jdbc.queryForObject("insert into direct_message (conversation_id, sender_id, content, client_msg_id) values (?, ?, ?, ?) returning id",
                Long.class, conv, userId(who.email()), content, clientMsgId);
    }

    private long sendImage(Account who, long conv, String clientMsgId) throws Exception {
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(300, 500, BufferedImage.TYPE_INT_RGB), "png", png);
        var r = api.postMultipart("/api/conversations/" + conv + "/images?clientMsgId=" + clientMsgId, "file", "a.png", "image/png", png.toByteArray(), who.accessToken());
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.<Number>at("$.id").longValue();
    }

    private long report(Account reporter, long conv) {
        var r = api.post("/api/reports", Json.of("conversationId", conv, "reason", "INSULT"), reporter.accessToken());
        assertThat(r.status()).isEqualTo(201);
        return r.<Number>at("$.id").longValue();
    }

    @Test
    @DisplayName("Người bị báo cáo sửa tin SAU khi bị báo cáo: admin thấy bản mới, bản GỐC và giờ sửa; người dùng thì không thấy bản gốc")
    void adminSeesOriginalOfEditedMessage() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        long id = send(reported, conv, "m-1", "You are an idiot");
        long reportId = report(reporter, conv);
        assertThat(api.put("/api/conversations/" + conv + "/messages/" + id, Json.of("content", "Have a nice day"), reported.accessToken()).status()).isEqualTo(200);

        var r = adminGet(admin, "/reports/" + reportId);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.transcript[0].content")).isEqualTo("Have a nice day");
        assertThat(r.<String>at("$.transcript[0].originalContent")).isEqualTo("You are an idiot");
        assertThat(r.<String>at("$.transcript[0].editedAt")).isNotBlank();
        assertThat(r.<Boolean>at("$.transcript[0].deleted")).isFalse();
        assertThat(r.<String>at("$.transcript[0].role")).isEqualTo("REPORTED");
        assertThat(api.get("/api/conversations/" + conv + "/messages", reporter.accessToken()).body()).doesNotContain("idiot");
    }

    @Test
    @DisplayName("Người bị báo cáo thu hồi tin SAU khi bị báo cáo: admin vẫn đọc được nội dung gốc (đánh dấu đã thu hồi); người dùng không thấy gì")
    void adminSeesMessageDeletedAfterReport() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        long id = send(reported, conv, "m-1", "Send me money or else");
        long reportId = report(reporter, conv);
        assertThat(api.delete("/api/conversations/" + conv + "/messages/" + id, reported.accessToken()).status()).isEqualTo(200);

        var r = adminGet(admin, "/reports/" + reportId);

        assertThat(r.<String>at("$.transcript[0].content")).isEqualTo("Send me money or else");
        assertThat(r.<Boolean>at("$.transcript[0].deleted")).isTrue();
        assertThat(api.get("/api/conversations/" + conv + "/messages", reporter.accessToken()).body()).doesNotContain("money");
    }

    @Test
    @DisplayName("Người bị báo cáo đã thu hồi tin TRƯỚC khi bị báo cáo: đã xóa thật, admin chỉ thấy tin đã thu hồi không còn nội dung")
    void adminCannotSeeMessageWipedBeforeReport() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        long id = send(reported, conv, "m-1", "Nasty words");
        assertThat(api.delete("/api/conversations/" + conv + "/messages/" + id, reported.accessToken()).status()).isEqualTo(200);
        long reportId = report(reporter, conv);

        var r = adminGet(admin, "/reports/" + reportId);

        assertThat(r.<Boolean>at("$.transcript[0].deleted")).isTrue();
        assertThat(r.<String>at("$.transcript[0].content")).isEmpty();
        assertThat(r.body()).doesNotContain("Nasty");
    }

    @Test
    @DisplayName("Tin ảnh hiện trong đoạn chat của admin kèm đường dẫn ảnh; ảnh bị thu hồi sau khi báo cáo vẫn còn đường dẫn cho admin")
    void adminSeesImages() throws Exception {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        long kept = sendImage(reported, conv, "img-1");
        long removed = sendImage(reported, conv, "img-2");
        long reportId = report(reporter, conv);
        assertThat(api.delete("/api/conversations/" + conv + "/messages/" + removed, reported.accessToken()).status()).isEqualTo(200);

        var r = adminGet(admin, "/reports/" + reportId);

        List<Number> ids = r.at("$.transcript[*].id");
        assertThat(ids).extracting(Number::longValue).containsExactly(kept, removed);
        assertThat(r.<String>at("$.transcript[0].type")).isEqualTo("IMAGE");
        assertThat(r.<String>at("$.transcript[0].imageUrl")).contains("chat/" + conv + "/");
        assertThat(r.<Boolean>at("$.transcript[1].deleted")).isTrue();
        assertThat(r.<String>at("$.transcript[1].imageUrl")).as("ảnh thu hồi sau khi bị báo cáo vẫn được giữ cho admin").contains("chat/" + conv + "/");
        assertThat(images.deletes()).isEmpty();
    }
}
