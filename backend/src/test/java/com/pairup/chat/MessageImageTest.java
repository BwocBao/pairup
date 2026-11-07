package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Gửi ảnh trong chat: POST /api/conversations/{id}/images?clientMsgId=... (multipart, phần "file"). */
class MessageImageTest extends ChatTestBase {

    private Api.Resp sendImage(Account who, long conv, String clientMsgId, byte[] content, String fileName, String contentType) {
        return api.postMultipart("/api/conversations/" + conv + "/images?clientMsgId=" + clientMsgId, "file", fileName, contentType, content, who.accessToken());
    }

    private Api.Resp sendPng(Account who, long conv, String clientMsgId) throws IOException {
        return sendImage(who, conv, clientMsgId, image(300, 500, "png"), "a.png", "image/png");
    }

    private static byte[] image(int w, int h, String format) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.CYAN);
        g.fillRect(0, 0, w, h);
        g.dispose();
        var out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private int imageRows() {
        return jdbc.queryForObject("select count(*) from direct_message where type = 'IMAGE'", Integer.class);
    }

    @Test
    @DisplayName("Gửi ảnh: tin IMAGE có imageUrl và content rỗng; ảnh cao 1200x2400 thu về 800x1600 (giữ tỉ lệ) lưu dưới tên ngẫu nhiên theo cuộc trò chuyện; người kia nhận MESSAGE, mọi máy của mình nhận ACK; lịch sử và danh sách đều có")
    void sendImageDeliversAndStores() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockA2 = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        var r = sendImage(a, conv, "img-1", image(1200, 2400, "png"), "man-hinh.png", "image/png");

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<String>at("$.type")).isEqualTo("IMAGE");
        assertThat(r.<String>at("$.content")).isEmpty();
        assertThat(r.<String>at("$.clientMsgId")).isEqualTo("img-1");
        assertThat(r.<Boolean>at("$.deleted")).isFalse();
        String url = r.at("$.imageUrl");
        assertThat(url).startsWith("https://img.test/").contains("chat/" + conv + "/");
        assertThat(images.uploads()).hasSize(1);
        String name = images.uploads().get(0);
        assertThat(name).startsWith("chat/" + conv + "/");
        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(images.get(name)));
        assertThat(stored.getWidth()).isEqualTo(800);
        assertThat(stored.getHeight()).isEqualTo(1600);
        var row = jdbc.queryForMap("select type, content, image_url, image_name, sender_id from direct_message");
        assertThat(row.get("type")).isEqualTo("IMAGE");
        assertThat(row.get("content")).isEqualTo("");
        assertThat(row.get("image_url")).isEqualTo(url);
        assertThat(row.get("image_name")).isEqualTo(name);
        assertThat(((Number) row.get("sender_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(jdbc.queryForObject("select last_message_at is not null from conversation where id = ?", Boolean.class, conv)).isTrue();

        String msg = sockB.awaitEvent("MESSAGE", WAIT);
        assertThat(msg).isNotNull();
        assertThat(JsonPath.<String>read(msg, "$.message.type")).isEqualTo("IMAGE");
        assertThat(JsonPath.<String>read(msg, "$.message.imageUrl")).isEqualTo(url);
        assertThat(sockA.awaitEvent("ACK", WAIT)).as("máy gửi").isNotNull();
        assertThat(sockA2.awaitEvent("ACK", WAIT)).as("máy khác của người gửi").isNotNull();
        assertThat(sockA.awaitEvent("MESSAGE", QUIET)).as("người gửi không nhận MESSAGE cho tin của mình").isNull();

        var history = api.get("/api/conversations/" + conv + "/messages", b.accessToken());
        assertThat(history.<String>at("$.messages[0].type")).isEqualTo("IMAGE");
        assertThat(history.<String>at("$.messages[0].imageUrl")).isEqualTo(url);
        var list = api.get("/api/conversations", b.accessToken());
        assertThat(list.<String>at("$[0].lastMessage.type")).isEqualTo("IMAGE");
        assertThat(list.<Number>at("$[0].unreadCount").longValue()).isEqualTo(1);
    }

    @Test
    @DisplayName("Ảnh nhỏ hơn 1600 giữ nguyên kích thước và tỉ lệ; JPEG cũng được nhận")
    void smallImageKeepsSize() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(sendImage(a, conv, "small-1", image(300, 500, "jpg"), "s.jpg", "image/jpeg").status()).isEqualTo(200);

        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(images.get(images.uploads().get(0))));
        assertThat(stored.getWidth()).isEqualTo(300);
        assertThat(stored.getHeight()).isEqualTo(500);
    }

    @Test
    @DisplayName("Gửi trùng cùng clientMsgId: trả lại đúng tin đã có, KHÔNG tải ảnh lên lần nữa, ACK lại cho người gửi, không báo lại người nhận; mã dùng ở cuộc trò chuyện khác 409")
    void duplicateClientMsgId() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long conv = openConv(a, b);
        long other = openConv(a, c);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);
        var first = sendPng(a, conv, "dup-1");
        assertThat(sockB.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();

        var again = sendPng(a, conv, "dup-1");

        assertThat(again.status()).isEqualTo(200);
        assertThat(again.<Number>at("$.id").longValue()).isEqualTo(first.<Number>at("$.id").longValue());
        assertThat(again.<String>at("$.imageUrl")).isEqualTo(first.<String>at("$.imageUrl"));
        assertThat(images.uploads()).as("không tải lại").hasSize(1);
        assertThat(imageRows()).isEqualTo(1);
        assertThat(sockA.awaitEvent("ACK", WAIT)).as("ACK lại cho người gửi").isNotNull();
        assertThat(sockB.awaitEvent("MESSAGE", QUIET)).as("không báo lại người nhận").isNull();

        var reused = sendPng(a, other, "dup-1");
        assertThat(reused.status()).isEqualTo(409);
        assertThat(reused.code()).isEqualTo("CLIENT_MSG_ID_REUSED");
        assertThat(images.uploads()).hasSize(1);
    }

    @Test
    @DisplayName("Bốn yêu cầu cùng clientMsgId chạy đua: đúng MỘT tin và MỘT ảnh còn lại trên kho ảnh (ảnh của các yêu cầu thua bị xóa), tất cả nhận cùng một tin")
    void concurrentSameClientMsgId() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        byte[] png = image(300, 500, "png");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Api.Resp>> calls = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                calls.add(pool.submit(() -> {
                    go.await();
                    return sendImage(a, conv, "race-1", png, "a.png", "image/png");
                }));
            }
            go.countDown();
            List<Long> ids = new ArrayList<>();
            for (var f : calls) {
                var r = f.get();
                assertThat(r.status()).as(r.body()).isEqualTo(200);
                ids.add(r.<Number>at("$.id").longValue());
            }
            assertThat(ids).containsOnly(ids.get(0));
        } finally {
            pool.shutdownNow();
        }

        assertThat(imageRows()).isEqualTo(1);
        String keptUrl = jdbc.queryForObject("select image_name from direct_message where type = 'IMAGE'", String.class);
        assertThat(images.storedCount()).as("chỉ còn ảnh của tin thắng cuộc").isEqualTo(1);
        assertThat(images.get(keptUrl)).isNotNull();
    }

    @Test
    @DisplayName("Ảnh không hợp lệ: không phải ảnh, GIF, ảnh hỏng, quá nhỏ đều 400 INVALID_IMAGE; sai phần file hoặc clientMsgId sai dạng 400; không lưu gì, không gọi kho ảnh")
    void invalidInputs() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        byte[] truncated = image(400, 800, "png");

        var text = sendImage(a, conv, "bad-1", "khong phai anh".getBytes(), "x.png", "image/png");
        var gif = sendImage(a, conv, "bad-2", image(300, 500, "gif"), "x.gif", "image/gif");
        var broken = sendImage(a, conv, "bad-3", java.util.Arrays.copyOf(truncated, truncated.length / 2), "x.png", "image/png");
        var tiny = sendImage(a, conv, "bad-4", image(20, 20, "png"), "x.png", "image/png");
        var wrongPart = api.postMultipart("/api/conversations/" + conv + "/images?clientMsgId=bad-5", "anh", "a.png", "image/png", image(300, 500, "png"), a.accessToken());
        var badId = sendImage(a, conv, "bad%20id!", image(300, 500, "png"), "a.png", "image/png");
        var noId = api.postMultipart("/api/conversations/" + conv + "/images", "file", "a.png", "image/png", image(300, 500, "png"), a.accessToken());

        for (var r : List.of(text, gif, broken, tiny)) {
            assertThat(r.status()).as(r.body()).isEqualTo(400);
            assertThat(r.code()).isEqualTo("INVALID_IMAGE");
        }
        assertThat(wrongPart.status()).isEqualTo(400);
        assertThat(badId.status()).isEqualTo(400);
        assertThat(badId.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(noId.status()).isEqualTo(400);
        assertThat(images.uploads()).isEmpty();
        assertThat(imageRows()).isZero();
    }

    @Test
    @DisplayName("Tệp quá 2 MB thì 413 PAYLOAD_TOO_LARGE, không lưu gì")
    void tooLarge() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        byte[] big = new byte[2_300_000];
        new java.util.Random(9).nextBytes(big);

        var r = sendImage(a, conv, "big-1", big, "to.png", "image/png");

        assertThat(r.status()).isEqualTo(413);
        assertThat(r.code()).isEqualTo("PAYLOAD_TOO_LARGE");
        assertThat(images.uploads()).isEmpty();
    }

    @Test
    @DisplayName("Quyền: người ngoài cuộc trò chuyện 404, chưa đăng nhập 401, đang chặn nhau (bên nào chặn cũng vậy) 403 BLOCKED; không lưu gì")
    void permissions() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var stranger = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(sendPng(stranger, conv, "perm-1").status()).isEqualTo(404);
        assertThat(api.postMultipart("/api/conversations/" + conv + "/images?clientMsgId=perm-2", "file", "a.png", "image/png", image(300, 500, "png"), null).status()).isEqualTo(401);
        assertThat(api.post("/api/conversations/" + conv + "/block", null, b.accessToken()).status()).isIn(200, 204);
        var byBlocked = sendPng(a, conv, "perm-3");
        var byBlocker = sendPng(b, conv, "perm-4");

        assertThat(byBlocked.status()).isEqualTo(403);
        assertThat(byBlocked.code()).isEqualTo("BLOCKED");
        assertThat(byBlocker.status()).isEqualTo(403);
        assertThat(images.uploads()).isEmpty();
        assertThat(imageRows()).isZero();
    }

    @Test
    @DisplayName("Kho ảnh lỗi: 502 IMAGE_UPLOAD_FAILED và chưa ghi tin nào; kho ảnh chạy lại thì gửi lại cùng clientMsgId được")
    void storageFailure() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        images.setFailing(true);

        var failed = sendPng(a, conv, "flaky-1");

        assertThat(failed.status()).isEqualTo(502);
        assertThat(failed.code()).isEqualTo("IMAGE_UPLOAD_FAILED");
        assertThat(imageRows()).isZero();

        images.setFailing(false);
        assertThat(sendPng(a, conv, "flaky-1").status()).isEqualTo(200);
        assertThat(imageRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Mỗi người tối đa 10 ảnh mỗi 10 phút: ảnh thứ 11 bị 429, người khác không bị ảnh hưởng")
    void rateLimited() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        for (int i = 1; i <= 10; i++) {
            assertThat(sendPng(a, conv, "rl-" + i).status()).as("ảnh thứ " + i).isEqualTo(200);
        }

        var eleventh = sendPng(a, conv, "rl-11");

        assertThat(eleventh.status()).isEqualTo(429);
        assertThat(eleventh.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(sendPng(b, conv, "rl-b-1").status()).isEqualTo(200);
        assertThat(imageRows()).isEqualTo(11);
    }

    @Test
    @DisplayName("Người nhận offline có mã thiết bị nhận thông báo đẩy MESSAGE loại IMAGE với dòng xem trước \"Đã gửi một ảnh\"")
    void offlineRecipientGetsImagePush() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        assertThat(api.post("/api/notifications/register-token", Json.of("fcmToken", "tok-b-image"), b.accessToken()).status()).isEqualTo(204);

        assertThat(sendPng(a, conv, "push-1").status()).isEqualTo(200);

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b-image", "MESSAGE")).hasSize(1));
        var data = push.to("tok-b-image", "MESSAGE").get(0).data();
        assertThat(data).containsEntry("preview", "Đã gửi một ảnh").containsEntry("messageType", "IMAGE")
                .containsEntry("conversationId", String.valueOf(conv)).containsEntry("unreadCount", "1");
    }
}
