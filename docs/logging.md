# Log của PairUp

Tài liệu này mô tả cách hệ thống ghi log, cách đọc, và cách gom log tập trung. Lệnh chạy ở thư mục gốc của repo (trên máy chủ: `~/pairup`).

## 1. Ba lớp ghi lại, mỗi lớp một việc

| Lớp | Ghi gì | Ở đâu | Xem bằng |
|---|---|---|---|
| **nginx** (cổng vào) | Mỗi yêu cầu một dòng: IP, giờ, yêu cầu, mã, kích thước, chương trình gọi, `rid`, thời gian | log container `nginx` | `docker compose ... logs -f nginx` |
| **backend** (ứng dụng) | Mỗi yêu cầu một dòng truy cập; sự kiện nghiệp vụ (đăng nhập, kết bạn, cuộc gọi, admin); lỗi kèm stack trace | log container `backend` | `docker compose ... logs -f backend` |
| **CSDL** (bảng `admin_action_log`) | Thao tác của admin (khóa, mở khóa, xử lý báo cáo): ai, làm gì, với ai, lý do, IP. Ghi cùng giao dịch với thao tác, không sửa, không xóa | PostgreSQL, xem ở trang Nhật ký của web admin | web admin hoặc SQL |

Hai lớp đầu là log luồng (mất khi quá hạn lưu). Lớp thứ ba là dữ liệu lâu dài, dùng để truy trách nhiệm.

## 2. Mã yêu cầu (`requestId`)

Mỗi yêu cầu HTTP có một mã 32 ký tự. Mã do nginx sinh (`$request_id`), gửi cho backend qua header `X-Request-Id`, và backend trả lại đúng mã đó trong header phản hồi. Mọi dòng log trong cùng yêu cầu mang mã này (nginx ghi là `rid=...`, backend ghi là `requestId`). **Người dùng báo lỗi kèm mã này thì tìm ra đúng yêu cầu ở cả nginx lẫn backend.**

- Gọi trực tiếp backend không qua nginx thì backend tự sinh mã.
- Mã do bên ngoài gửi chỉ được nhận nếu là chữ, số, `.`, `_`, `-` dài 8 đến 64 ký tự; sai thì bị bỏ và sinh mã mới (chống chèn dòng log giả qua header).
- Sự kiện chạy nền (quét cuộc gọi hết hạn, dọn dữ liệu) không thuộc yêu cầu HTTP nào nên không có mã.

## 3. Hai định dạng log của backend

Chọn bằng biến `LOG_FORMAT` trong `deploy/prod.env` (compose chuyển thành `LOGGING_STRUCTURED_FORMAT_CONSOLE`):

- **Để trống (mặc định): dạng chữ**, dễ đọc trên màn hình. Dòng bắt đầu bằng mã yêu cầu trong ngoặc vuông:

```
2026-11-11T07:52:45.346Z  WARN 1 --- [pairup-backend] [nio-8080-exec-2] [e514ebb6...] pairup.event : auth.login.failed reason=wrong_password email=an***@pairup.test
2026-11-11T07:52:45.355Z  INFO 1 --- [pairup-backend] [nio-8080-exec-2] [e514ebb6...] pairup.access: POST /api/auth/login 401 83ms INVALID_CREDENTIALS
```

- **`LOG_FORMAT=logstash`: mỗi dòng một JSON**, máy đọc được, mỗi giá trị là một trường riêng:

```json
{"@timestamp":"...","message":"POST /api/calls/6cc7.../end 200 30ms","logger_name":"pairup.access","level":"INFO",
 "userId":"2","requestId":"bdb75638...","ip":"172.23.0.1","event":"http.request","method":"POST","path":"/api/calls/6cc7.../end","status":200,"durationMs":30}
```

Dùng dạng chữ khi đọc bằng mắt (demo, gỡ lỗi nhanh). Dùng JSON khi gom log vào Loki.

Muốn xem JSON dễ đọc trên máy chủ (cần cài `jq` một lần: `sudo apt install -y jq`):

```bash
cd ~/pairup && docker compose --env-file deploy/prod.env -f deploy/docker-compose.prod.yml -f deploy/docker-compose.fcm.yml logs -f --tail 20 --no-log-prefix backend | jq -r '"\(.["@timestamp"][11:19]) \(.level) \(.message)"'
```

## 4. Dòng nhật ký truy cập (logger `pairup.access`)

Mỗi yêu cầu HTTP một dòng, khi yêu cầu xong: phương thức, đường dẫn (**không kèm query**), mã trạng thái, thời gian xử lý (ms), mã lỗi nghiệp vụ nếu có. `userId` (nếu đã đăng nhập) và `ip` nằm sẵn trong dòng. Mức `INFO` với mã dưới 500, `WARN` với 5xx. `/actuator/**` (kiểm tra sức khỏe) không ghi.

## 5. Sự kiện nghiệp vụ (logger `pairup.event`, trường `event`)

| Sự kiện | Mức | Khi nào | Trường chính |
|---|---|---|---|
| `auth.register` | INFO | Đăng ký | `userId` |
| `auth.email.verified` | INFO | Nhập đúng mã xác nhận email | `userId` |
| `auth.login.success` | INFO | Đăng nhập thành công | `userId`, `device` |
| `auth.login.failed` | WARN | Sai email hoặc mật khẩu | `reason` (`unknown_email` hoặc `wrong_password`), `email` đã che (`an***@...`) |
| `auth.login.blocked` | WARN/INFO | Mật khẩu đúng nhưng tài khoản bị khóa hoặc chưa xác nhận email | `reason`, `userId` |
| `auth.logout`, `auth.logout.all`, `auth.logout.others` | INFO | Đăng xuất | `userId` |
| `auth.password.changed`, `auth.password.change_failed` | INFO/WARN | Đổi mật khẩu | `userId` |
| `auth.password.reset_requested`, `auth.password.reset` | INFO | Quên mật khẩu: xin mã, đặt lại xong | `userId` |
| `auth.refresh.reuse_detected` | WARN | Refresh token cũ bị dùng lại (nghi bị đánh cắp), thu hồi cả thiết bị | `userId`, `familyId` |
| `auth.refresh.blocked` | WARN | Làm mới token của tài khoản đã bị khóa | `userId` |
| `ratelimit.exceeded` | WARN | Vượt giới hạn tần suất (trả 429) | `rule` (loại khóa), `limit`. **Không** ghi email hay IP của người gọi |
| `friend.requested`, `friend.accepted`, `friend.declined`, `friend.removed` | INFO | Kết bạn | mã người dùng, `conversationId` |
| `call.started`, `call.accepted`, `call.rejected`, `call.cancelled`, `call.expired`, `call.ended`, `call.busy` | INFO | Vòng đời cuộc gọi | `callId`, `callerId`, `calleeId`, `durationSeconds` (khi kết thúc) |
| `admin.login.success`, `admin.login.denied` | INFO/WARN | Đăng nhập web admin; người thường thử vào | `userId` |
| `admin.action` | INFO | Mỗi thao tác của admin (bản sao của dòng `admin_action_log`) | `adminId`, `action`, `targetType`, `targetId` |

Sự kiện cuộc gọi và kết bạn được ghi **sau khi giao dịch commit**, nên log không bao giờ nói một việc mà database không có.

## 6. Quy tắc an toàn dữ liệu (bắt buộc giữ khi thêm log)

Log đi qua nhiều nơi (màn hình, file, Loki, Grafana), nên **không bao giờ** ghi:

- mật khẩu, token (access, refresh, resetToken), mã 6 số, khóa bí mật;
- nội dung tin nhắn;
- lý do admin gõ vào (văn bản tự do, có thể chứa dữ liệu cá nhân);
- query string của URL;
- email đầy đủ: dùng `LogMask.email(...)` (`an***@pairup.test`) hoặc ghi `userId`.

`EventLog` còn tự làm sạch giá trị chữ (bỏ xuống dòng và ký tự điều khiển, cắt 200 ký tự) để người dùng không chèn được dòng log giả. `RequestLogTest` kiểm tra các điều trên.

Ngoại lệ có chủ ý duy nhất: `MAIL_MODE=log` in cả mã xác nhận ra log để phát triển trên máy. **Không dùng khi chạy thật.**

## 7. Thêm một sự kiện mới

```java
EventLog.info("tên.nhóm.hành_động", "userId", id, "conversationId", conv);   // tham số theo cặp (tên, giá trị)
EventLog.warn("auth.something.suspicious", "userId", id);
```

Đặt tên theo dạng `nhóm.hành_động`; nhóm hiện có: `auth`, `friend`, `call`, `admin`, `ratelimit`. Thêm dòng vào bảng ở mục 5. Nếu sự kiện đến từ một việc đã lưu vào CSDL, ghi log trong một `@TransactionalEventListener(phase = AFTER_COMMIT)` (xem `CallEventLogger`) thay vì ngay trong giao dịch.

## 8. Giới hạn dung lượng log

`docker-compose.prod.yml` giới hạn log của mọi container: 3 file x 10 MB (30 MB mỗi container), cũ hơn tự bị xóa. Docker mặc định **không giới hạn** và sẽ lấp đầy ổ đĩa sau vài tuần.

## 9. Gom log tập trung (Loki + Alloy + Grafana)

Tùy chọn, để tìm và đếm log trên một trang web thay vì đọc từng container.

```
container --(Alloy đọc qua docker.sock)--> Loki (lưu 7 ngày) <--(truy vấn)-- Grafana
```

### Bật

1. Trong `deploy/prod.env` thêm hai dòng: `LOG_FORMAT=logstash` và `GRAFANA_ADMIN_PASSWORD=<mật khẩu>` (tự đặt, không dùng lại mật khẩu khác).
2. Chạy (đủ các file đang dùng, thêm file logging cuối cùng; bỏ file fcm nếu không dùng thông báo đẩy):

```bash
cd ~/pairup && docker compose --env-file deploy/prod.env -f deploy/docker-compose.prod.yml -f deploy/docker-compose.fcm.yml -f deploy/docker-compose.logging.yml up -d
```

Backend được tạo lại để nhận `LOG_FORMAT`. Đã dùng file logging một lần thì **các lần chạy sau cũng phải có đủ file đó**, nếu không compose bỏ Loki, Alloy, Grafana khỏi lệnh (container cũ vẫn chạy nhưng không còn được quản lý cùng).

### Xem

Grafana chỉ mở ở localhost của **máy chủ**, không ra Internet. Từ máy bạn mở đường hầm SSH rồi vào trình duyệt:

```cmd
ssh -i D:\dev\secrets\pairup_key.pem -L 3000:localhost:3000 azureuser@pairup.indonesiacentral.cloudapp.azure.com
```

Mở `http://localhost:3000`, tài khoản `admin`, mật khẩu `GRAFANA_ADMIN_PASSWORD`. Bảng điều khiển **PairUp - Nhật ký** có sẵn: yêu cầu theo mã trạng thái, sự kiện theo loại, số đăng nhập thất bại, số lỗi, ô **tìm theo mã yêu cầu** (nhập mã `rid`/`requestId` là ra dòng của cả nginx và backend), danh sách sự kiện nghiệp vụ, cảnh báo và lỗi.

### Truy vấn mẫu (LogQL, ô Explore của Grafana)

| Muốn xem | Truy vấn |
|---|---|
| Mọi lần đăng nhập thất bại | `{service="backend", event="auth.login.failed"}` |
| Mọi cuộc gọi bắt đầu | `{service="backend", event="call.started"}` |
| Lỗi và cảnh báo | `{service="backend", level=~"WARN\|ERROR"}` |
| Một yêu cầu theo mã (cả nginx lẫn backend) | `{service=~"backend\|nginx"} \|= "<mã>"` |
| Mọi việc của một người dùng | `{service="backend"} \| json \| userId="2"` |
| Yêu cầu chậm (trên 1 giây) | `{service="backend", event="http.request"} \| json \| durationMs > 1000` |
| Số yêu cầu 5xx qua nginx, mỗi phút | `sum(count_over_time({service="nginx", status=~"5.."}[1m]))` |

`level`, `event`, `status`, `service` là **nhãn** (lọc rất nhanh). `requestId`, `userId`, `ip` cố ý **không** làm nhãn (quá nhiều giá trị sẽ làm Loki chậm): lọc bằng `| json | userId="2"` như bảng trên.

### Tắt hoặc gỡ

Chỉ dừng gom log: `docker compose ... -f deploy/docker-compose.logging.yml stop loki alloy grafana` (log cũ vẫn còn trong volume). Muốn bỏ hẳn kể cả log đã lưu: `down -v` với đủ các file, **lệnh này xóa luôn dữ liệu PostgreSQL**, nên chỉ dùng khi chủ ý.

### Bộ nhớ

Đo trên bản chạy ở máy phát triển: Loki khoảng 90 MB, Alloy 40 MB, Grafana 70 MB (giới hạn đặt 512, 256, 384 MB). Con số có thể lớn hơn khi log nhiều; máy 4 GB nên bật theo giai đoạn.

### Bảo mật của phần gom log

- Alloy mount `docker.sock` (chỉ đọc). Ai điều khiển được socket này là điều khiển được cả máy chủ, nên chỉ dùng image gốc của Grafana, không mở cổng của Alloy và Loki ra ngoài.
- Grafana có mật khẩu admin; chỉ mở ở `127.0.0.1`, truy cập qua đường hầm SSH (cần khóa `.pem`).
- Log đã loại mật khẩu, token, nội dung tin nhắn (mục 6), nhưng vẫn chứa mã người dùng, IP và email đã che: coi Grafana là công cụ nội bộ.

## 10. Chưa làm (có chủ ý)

- Log tin nhắn chat, ghép cặp, WebSocket kết nối và ngắt: chưa có sự kiện riêng (xem dòng truy cập `/ws` và log lỗi).
- Cảnh báo tự động (ví dụ báo khi có nhiều 5xx): Grafana làm được, chưa cấu hình.
- Truy vết phân tán (OpenTelemetry/tracing): vượt phạm vi đồ án; `requestId` đã đủ để lần theo một yêu cầu qua nginx và backend.
- Log nhiều máy chủ: hiện một máy, Loki chạy một tiến trình.
