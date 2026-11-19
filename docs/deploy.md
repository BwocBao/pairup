# Triển khai PairUp (bản chạy thật)

Tài liệu này nói về `deploy/docker-compose.prod.yml`. Nếu bạn chỉ cần chạy thử backend trên máy để làm app, dùng `deploy/docker-compose.yml` (xem phần đầu file đó).

## 1. Các file trong `deploy/` dùng làm gì

| File | Dùng khi |
|---|---|
| `docker-compose.dev.yml` | Sửa code backend: chỉ bật PostgreSQL (cổng 5433), Redis và RabbitMQ (cổng 5672, giao diện quản trị 15672, chỉ mở cho máy bạn), backend chạy bằng IDE |
| `docker-compose.yml` | Thử nghiệm trên máy, người làm app không cần cài Java. Có dữ liệu demo, khóa mặc định **công khai** |
| `docker-compose.fcm.yml` | File **bổ sung** (không chạy một mình) để bật thông báo đẩy FCM, gộp với `docker-compose.yml` hoặc `docker-compose.prod.yml` |
| **`docker-compose.prod.yml`** | **Máy chủ thật** (Azure) và thử cấu hình thật trên máy. Khóa qua file môi trường, có HTTPS, không mở cổng CSDL |
| `nginx/nginx.conf` | Cổng vào của bản thật: HTTPS, `/api`, `/ws`, web admin |
| `docker-compose.logging.yml` | File **bổ sung** (tùy chọn) để gom log vào Loki + Grafana, gộp với `docker-compose.prod.yml`; cấu hình ở `logging/`. Xem [logging.md](logging.md) |
| `prod.env.example` | Mẫu file cấu hình cho bản thật; chép thành `prod.env` rồi điền |
| `scripts/make-self-signed-cert.sh` | Tạo chứng chỉ HTTPS tự ký để **thử trên máy** |

Khác biệt chính của bản thật so với bản thử nghiệm:

- Mật khẩu PostgreSQL, `RABBITMQ_PASSWORD`, `JWT_SECRET`, `EMAIL_CODE_SECRET`, tài khoản admin **bắt buộc tự đặt**; thiếu thì compose dừng và báo tên biến.
- `PRACTICE_DEV`, `MATCH_ALLOW_REMATCH` bị đặt cứng `false`; `DEMO_SEED` và `SWAGGER_ENABLED` mặc định `false` (bật tạm bằng `prod.env` khi cần, ví dụ xem Swagger lúc demo).
- Không mở cổng PostgreSQL, Redis, RabbitMQ, backend ra ngoài. Chỉ nginx mở 80 và 443.
- Tên dự án khác (`pairup-prod`) nên dữ liệu ở volume riêng, không lẫn với dữ liệu demo.
- Redis ghi đĩa (`appendonly`) để khởi động lại không mất danh sách token đã thu hồi.
- RabbitMQ (hàng đợi việc nền của gia sư AI và báo cáo) có volume riêng, giới hạn 512 MB (ước lượng, chưa đo). Cách hoạt động, xem hàng đợi và xử lý việc nằm ở hàng thư chết: [messaging.md](messaging.md).
- `ml-service` (bộ phân loại tin độc hại, FastAPI) chạy cùng, không mở cổng, giới hạn 384 MB (đo thật khoảng 195 MiB). Ảnh chỉ chứa mã; **file mô hình `.pkl` (14 MB) không nằm trong Git**, phải chép thư mục `ml-service/models` lên máy chủ (hoặc đặt `ML_MODELS_DIR` trong `prod.env`). Thiếu thì container không healthy và báo cáo vẫn vào hàng chờ, chỉ thiếu điểm AI (`ai_status = FAILED`); đặt `ML_MODE=off` để tắt hẳn. Chi tiết, kết quả đo và giới hạn: [ml-service.md](ml-service.md).
- Log của mọi container bị giới hạn 3 file x 10 MB; backend ghi mã yêu cầu, nhật ký truy cập và sự kiện nghiệp vụ (đăng nhập, kết bạn, cuộc gọi), nginx ghi `rid=` cùng mã. Chi tiết: [logging.md](logging.md).

## 2. Thử cấu hình thật trên máy của bạn (Bước 3)

Mục đích: bắt lỗi cấu hình trước khi lên máy chủ. Không tốn tiền.

1. Chép `deploy/prod.env.example` thành `deploy/prod.env` và điền các biến **bắt buộc** (sinh chuỗi ngẫu nhiên bằng lệnh trong file mẫu). Thử trên máy thì đặt `MAIL_MODE=log` để đọc mã xác nhận trong log.
2. Tạo chứng chỉ tự ký:

   ```bash
   deploy/scripts/make-self-signed-cert.sh localhost
   ```

3. Nếu cổng 80 hoặc 443 trên máy đã bị chiếm, thêm vào `prod.env`: `HTTP_PORT=8088` và `HTTPS_PORT=8443`.
4. Chạy:

   ```bash
   docker compose --env-file deploy/prod.env -f deploy/docker-compose.prod.yml up -d --build
   ```

5. Kiểm tra (chứng chỉ tự ký nên dùng `-k`):

   ```bash
   curl -k https://localhost:8443/api/auth/login -H "Content-Type: application/json" -d '{"email":"a@b.c","password":"x"}'
   ```

6. Xem mức dùng bộ nhớ và log:

   ```bash
   docker stats --no-stream
   docker compose --env-file deploy/prod.env -f deploy/docker-compose.prod.yml logs backend
   ```

7. Dừng và xóa dữ liệu thử: `docker compose --env-file deploy/prod.env -f deploy/docker-compose.prod.yml down -v`.

## 3. Kết quả thử trên máy (10/11/2026)

Đã chạy `docker-compose.prod.yml` trên máy Windows (Docker 28.5.1, nginx 1.27, cổng 8088 và 8443 vì 80 và 443 đã bị chiếm). Tất cả kiểm tra bên dưới đạt trừ khi ghi khác:

- Thiếu biến bắt buộc thì compose dừng và báo tên biến. Chỉ nginx mở cổng ra máy; PostgreSQL, Redis, backend chỉ có cổng nội bộ.
- Backend áp 16 migration, tạo tài khoản admin từ biến môi trường. Đăng ký, nhận mã, xác nhận email, đăng nhập, `/api/users/me` chạy qua nginx.
- `PRACTICE_DEV` và `DEMO_SEED` tắt (API thử trả 403, tài khoản demo không đăng nhập được). Tài khoản admin công khai `admin@pairup.test` bị từ chối.
- Swagger và tài liệu API: backend trả 404 khi gọi trực tiếp trong mạng Docker; qua cổng ngoài chỉ thấy trang web admin.
- Khóa JWT mặc định công khai không ký được token hợp lệ (đã có phép đối chứng: ký lại cùng nội dung bằng khóa thật thì được nhận).
- Cookie refresh của admin có `Secure` và `HttpOnly`.
- HTTP chuyển sang HTTPS. Ảnh 1,5 MB lên được tới backend; 6 MB bị nginx chặn 413.
- WebSocket: `wss://.../ws` bắt tay 101, STOMP `CONNECT` có token nhận `CONNECTED`, ping nhận pong, kết nối giữ được hơn 75 giây khi có nhịp tim, `CONNECT` không token bị `ERROR`.
- Tắt rồi bật lại toàn bộ: dữ liệu (người dùng, migration) còn nguyên, backend phục vụ lại sau khoảng 15 giây; Redis có tệp ghi đĩa (AOF).
- Bộ nhớ lúc rảnh: nginx 13 MiB, admin-web 11 MiB, **backend 477 MiB** (giới hạn 1,25 GiB), PostgreSQL 78 MiB, Redis 7 MiB, tổng khoảng 585 MiB. **Chưa đo dưới tải** và chưa đo `evidence-service`. `ml-service` đã đo riêng (xem [ml-service.md](ml-service.md)): khoảng 195 MiB, chưa đo cùng lúc với các container còn lại.

Lưu ý phát hiện khi thử:

1. **Chuyển hướng HTTP sang HTTPS không kèm cổng**: chỉ sai khi thử trên máy với cổng khác 443. Trên máy chủ thật (80 và 443) đúng.
2. **Trình duyệt kết nối WebSocket bị từ chối 403** vì trình duyệt luôn gửi header `Origin` và backend không cho nguồn lạ (`pairup.websocket.allowed-origins`). App Android không gửi `Origin` nên không bị ảnh hưởng. Chỉ cần khai báo nếu sau này có trang web dùng WebSocket.
3. **Dòng log "Using generated security password"** do Spring Boot in ra lúc khởi động. Đã thử: mật khẩu đó **không dùng được** (HTTP Basic trả 401). Chỉ là nhiễu trong log, chưa tắt vì cần sửa code backend.
4. `proxy_read_timeout 3600s` cho `/ws` là phòng xa. Bài thử có nhịp tim từ hai phía nên chưa chứng minh được mặc định 60 giây là không đủ.
5. Backend và nginx **chưa có healthcheck** trong compose; nginx dùng biến để tìm backend nên khởi động trước vẫn chạy (trả 502 tới khi backend sẵn sàng).

## 4. Các bước còn lại (chưa viết chi tiết)

Bước 4 đến 6: tạo máy ảo Azure, chép mã, tạo `prod.env` **trên máy ảo**, cấp chứng chỉ Let's Encrypt, đổi `API_BASE_URL` của app. Xem kế hoạch Azure (ngoài repo) và danh sách "Việc phải làm TRƯỚC KHI triển khai thật" trong đặc tả.
