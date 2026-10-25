# WebSocket (STOMP) cho app Android

Tài liệu cho người làm app. Swagger **không** mô tả WebSocket nên cần file riêng này. Mọi thứ ở đây đã có test tự động trong
`backend/src/test/java/com/pairup/realtime/`; file `backend/src/test/java/com/pairup/support/RawStomp.java` là một client mẫu
bằng Java, bạn xem để biết cách gửi và đọc từng khung.

## 1. Tóm tắt

| | |
|---|---|
| Địa chỉ | `ws://<máy chủ>:8080/ws` (máy ảo Android gọi máy tính: `ws://10.0.2.2:8080/ws`); khi chạy thật là `wss://...` |
| Giao thức | STOMP 1.2 chạy trên WebSocket thuần (không dùng SockJS) |
| Xác thực | JWT `accessToken` đặt trong **header của khung `CONNECT`**. **Không** đặt token trên đường dẫn |
| Nhịp tim | Khai `heart-beat:10000,10000`, **app phải gửi một ký tự xuống dòng `\n` mỗi 10 giây** |
| Số kết nối | Tối đa 5 mỗi tài khoản, mỗi kết nối sống tối đa 24 giờ |

Cần một thư viện WebSocket (OkHttp có sẵn `WebSocket`) và tự gửi/nhận khung STOMP, hoặc một thư viện STOMP. Khung STOMP chỉ là chữ.

## 2. Một khung STOMP trông thế nào

Dòng lệnh, các dòng header `tên:giá trị`, **một dòng trống**, nội dung, rồi ký tự NUL (`\0`, mã 0) kết thúc. Mỗi khung là
**một tin WebSocket kiểu chữ**.

```text
CONNECT
accept-version:1.2
heart-beat:10000,10000
Authorization:Bearer eyJhbGciOi...

^@
```
(`^@` là ký tự NUL.)

## 3. Quy trình kết nối, từng bước

1. **Mở WebSocket** tới `/ws`. Không cần header gì khi bắt tay.
2. **Gửi ngay khung `CONNECT`** (trong vòng 5 giây, quá hạn server đóng kết nối mã `4400`), kèm `Authorization: Bearer <accessToken>`.
3. Server trả `CONNECTED`:
   ```text
   CONNECTED
   version:1.2
   heart-beat:10000,10000
   ```
   Nếu sai token, server trả `ERROR` rồi đóng kết nối (xem mục 5).
4. **Đăng ký các kênh** cần nghe bằng `SUBSCRIBE` (xem mục 4). Nên đăng ký `/user/queue/errors` trước tiên.
5. **Gửi nhịp tim:** cứ 10 giây gửi một tin chữ chỉ có ký tự `\n`. Im lặng quá khoảng 20 giây thì server coi là mất kết nối và đóng.
6. Khi muốn thoát, gửi `DISCONNECT` rồi đóng WebSocket.

Mẫu đăng ký và gửi:

```text
SUBSCRIBE
id:sub-0
destination:/user/queue/pong

^@
```
```text
SEND
destination:/app/ping
content-type:application/json

{"echo":"xin chào"}^@
```
Server trả vào kênh đã đăng ký:
```text
MESSAGE
destination:/user/queue/pong
subscription:sub-0
message-id:...

{"userId":42,"serverTime":"2026-10-25T10:00:00.123Z","echo":"xin chào"}^@
```

## 4. Các kênh hiện có

Quy ước tên: `/app/...` là app **gửi** tới code của server; `/user/queue/...` là kênh **riêng của mình** (người khác đăng ký cùng
tên cũng không nghe được tin của mình). Kênh `/topic/...` hiện **bị cấm** đăng ký, từng chức năng sẽ mở riêng khi cần.

| Hướng | Kênh | Nội dung | Ghi chú |
|---|---|---|---|
| App gửi | `/app/ping` | `{"echo":"..."}` (tùy chọn, tối đa 200 ký tự) | Dùng để thử đã kết nối đúng tài khoản chưa |
| Server trả | `/user/queue/pong` | `{"userId":42,"serverTime":"...","echo":"..."}` | Chỉ trả cho đúng kết nối đã gửi ping |
| Server trả | `/user/queue/errors` | `{"code":"BAD_MESSAGE","message":"...","details":null}` | Lỗi khi xử lý một tin của bạn. **Kết nối vẫn giữ** |

Các chức năng sau (ghép cặp, tin nhắn, cuộc gọi đến) sẽ thêm kênh vào bảng này.

**Luôn lấy "người gửi" từ server.** Đừng gửi trường kiểu `fromUserId` trong nội dung vì server không tin nó, danh tính lấy từ token lúc `CONNECT`.

## 5. Lỗi và mã đóng kết nối

### Khung `ERROR` (header `message`), sau đó server đóng kết nối
| `message` | Nguyên nhân | App làm gì |
|---|---|---|
| `UNAUTHORIZED` | Thiếu, sai, hết hạn hoặc đã bị thu hồi token | Làm mới token (`POST /api/auth/refresh`), được thì nối lại; không được thì về màn Đăng nhập |
| `TOO_MANY_CONNECTIONS` | Tài khoản đã mở 5 kết nối | Đóng kết nối cũ không dùng; đừng thử lại liên tục |
| `FORBIDDEN_DESTINATION` | Đăng ký hoặc gửi tới kênh không được phép | Lỗi lập trình của app, sửa tên kênh |

### Mã đóng WebSocket do server đặt
| Mã | Lý do | App làm gì |
|---|---|---|
| `4401` `REVOKED` | Phiên bị thu hồi (đăng xuất, đăng xuất mọi thiết bị, đổi mật khẩu, đặt lại mật khẩu, nghi bị đánh cắp token) | **Không** nối lại bằng token cũ. Làm mới token; thất bại thì về Đăng nhập |
| `4408` `MAX_AGE` | Kết nối đã sống 24 giờ | Nối lại bình thường |
| `4400` `NO_CONNECT` | Mở kết nối nhưng không gửi `CONNECT` kịp | Sửa app: gửi `CONNECT` ngay sau khi mở |
| `1009` | Khung quá lớn (tối đa 64 KB) | Sửa app: chia nhỏ hoặc dùng API thường |
| mất mạng, đóng bất thường | Mạng rớt | Tự nối lại (mục 6) |

### Bắt tay bị từ chối
`429`: quá 60 lần bắt tay mỗi phút từ một địa chỉ IP. Chờ rồi thử lại.

## 6. Tự nối lại khi mất mạng (app BẮT BUỘC làm)

WebSocket **không đảm bảo giao tin**: tin gửi lúc bạn đang rớt mạng là mất. Quy trình khuyến nghị:

1. Mất kết nối thì chờ rồi thử lại tăng dần: 1, 2, 4, 8, 16, tối đa 30 giây, **cộng thêm một chút ngẫu nhiên** (0 đến 1 giây) để nhiều máy không cùng nối lại một lúc (nhất là khi server khởi động lại).
2. Khi hệ điều hành báo mạng trở lại (`ConnectivityManager`), thử nối ngay, đừng chờ hết đếm.
3. Mỗi lần nối lại:
   - nếu `accessToken` đã hết hạn thì **làm mới bằng HTTP trước** (`POST /api/auth/refresh`, chỉ một lần dù nhiều nơi cùng cần);
   - mở WebSocket, gửi `CONNECT` kèm token;
   - **đăng ký lại mọi kênh** (kết nối mới không nhớ gì);
   - **lấy bù dữ liệu đã lỡ bằng API thường** (tin nhắn từ lần cuối nhận, trạng thái ghép cặp hiện tại). Các API này sẽ có cùng từng chức năng.
4. Khi app xuống nền lâu, nên đóng kết nối. Cuộc gọi đến lúc app đóng sẽ dùng thông báo đẩy (FCM), không dùng WebSocket.
5. Gặp `4401`: **dừng**, không thử nối lại bằng token cũ.

## 7. Giới hạn

| Giới hạn | Giá trị |
|---|---|
| Bắt tay mỗi IP | 60 lần/phút |
| Kết nối mỗi tài khoản | 5 |
| Kích thước một khung | 64 KB |
| Tuổi tối đa một kết nối | 24 giờ |
| Thời gian được im lặng sau khi mở (chưa `CONNECT`) | 5 giây |
| Nhịp tim | 10 giây một chiều; im lặng khoảng 20 giây thì bị đóng |

## 8. Việc server đóng kết nối khi thu hồi

Khi người dùng đăng xuất một thiết bị, đăng xuất mọi thiết bị, đổi mật khẩu, đặt lại mật khẩu, hoặc server phát hiện dùng lại
refresh token cũ, **mọi kết nối WebSocket của thiết bị hoặc tài khoản đó bị đóng ngay** với mã `4401`. Riêng khi chính bạn gọi
đổi mật khẩu thì kết nối của chính thiết bị đó cũng bị đóng: lưu token mới nhận từ API rồi nối lại bằng token mới.
