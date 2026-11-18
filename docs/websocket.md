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
5. **Gửi nhịp tim:** cứ 10 giây gửi một tin chữ chỉ có ký tự `\n`. Im lặng quá khoảng **30 đến 40 giây** thì server coi là mất kết nối và đóng.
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
| App gửi | `/app/dm/send` | `{"conversationId":12,"clientMsgId":"<uuid>","content":"Hi"}` | Gửi tin nhắn riêng (mục 9) |
| App gửi | `/app/dm/typing` | `{"conversationId":12}` | Báo mình đang nhập tin (mục 9) |
| Server trả | `/user/queue/dm` | `{"type":"MESSAGE" / "ACK" / "READ" / "TYPING" / "MESSAGE_EDITED" / "MESSAGE_DELETED", ...}` | Tin nhắn đến, xác nhận tin mình gửi, báo đã đọc, người kia đang nhập, tin được sửa hoặc thu hồi (mục 9) |
| Server trả | `/user/queue/friend` | `{"type":"FRIEND_REQUEST" / "FRIEND_ACCEPTED" / "FRIEND_DECLINED", "conversationId":12, "user":{...}}` | Lời mời kết bạn, hai bạn đã là bạn, bị từ chối (mục 11) |
| Server trả | `/user/queue/call` | `{"type":"INVITE" / "ACCEPTED" / "REJECTED" / "CANCELLED" / "EXPIRED" / "ENDED", "callId":"...", "conversationId":12, "peer":{...}, ...}` | Cuộc gọi video: đổ chuông, đã nhận, từ chối, hủy, hết hạn, kết thúc (mục 12) |
| Server trả | `/user/queue/match` | `{"type":"MATCH_FOUND","session":{...}}` | Đã tìm được người luyện, kèm `conversationId` (chat trong lúc gọi) và thông tin vào phòng gọi của riêng bạn (mục 13) |
| Server trả | `/user/queue/session` | `{"type":"PEER_DISCONNECTED" / "PEER_RECONNECTED" / "PEER_MEDIA" / "SESSION_ENDED", "sessionId":"...", ...}` | Người kia rớt mạng, quay lại, bật/tắt mic hoặc camera, hoặc buổi luyện đã kết thúc (mục 13) |
| Server trả | `/user/queue/presence` | `{"type":"PRESENCE","userId":7,"online":true}` | Một **người bạn** vừa online hoặc offline (mục 14) |
| App gửi | `/app/ai/say` | `{"sessionId":"...","text":"...","sttConfidence":0.9,"speakingSeconds":4.2,"clientTurnId":"t-1"}` | Người học nói một lượt với gia sư AI (mục 15) |
| App gửi | `/app/ai/interrupt` | `{"sessionId":"..."}` | "Ngắt": hủy lượt đang chờ gia sư đáp (mục 15) |
| App gửi | `/app/ai/hint` | `{"sessionId":"..."}` | "Tôi nên nói gì?" (mục 15) |
| Server trả | `/user/queue/ai` | `{"type":"ACK" / "REPLY_SENTENCE" / "REPLY_END" / "CORRECTION" / "HINT" / "INTERRUPTED" / "LIMIT_REACHED" / "ERROR", "sessionId":"...", ...}` | Server đã nhận lượt nói, lời đáp từng câu, hết lời đáp, sửa lỗi, gợi ý, đã ngắt, chạm giới hạn, gia sư lỗi (mục 15) |

Gia sư AI có `/app/ai/say`, `/app/ai/interrupt`, `/app/ai/hint` và `/user/queue/ai` (mục 15). Không có kênh chat riêng cho phòng luyện: chat lúc gọi dùng kênh tin nhắn riêng (mục 9).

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
   - **lấy bù dữ liệu đã lỡ bằng API thường** (tin nhắn từ lần cuối nhận, trạng thái ghép cặp hiện tại). Xem từng chức năng: tin nhắn mục 9, cuộc gọi mục 12, ghép cặp mục 13.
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
| Nhịp tim | 10 giây một chiều; im lặng khoảng 30 đến 40 giây thì bị đóng |

## 8. Việc server đóng kết nối khi thu hồi

Khi người dùng đăng xuất một thiết bị, đăng xuất mọi thiết bị, đổi mật khẩu, đặt lại mật khẩu, hoặc server phát hiện dùng lại
refresh token cũ, **mọi kết nối WebSocket của thiết bị hoặc tài khoản đó bị đóng ngay** với mã `4401`. Riêng khi chính bạn gọi
đổi mật khẩu thì kết nối của chính thiết bị đó cũng bị đóng: lưu token mới nhận từ API rồi nối lại bằng token mới.

## 9. Tin nhắn riêng (chat giữa hai người)

Gửi và nhận tin theo thời gian thực qua WebSocket. Danh sách cuộc trò chuyện, lịch sử và lấy bù tin đã lỡ dùng API REST (xem nhóm
**8. Tin nhắn** trong Swagger). **Tin được lưu vào CSDL trước rồi mới đẩy**, nên CSDL luôn là nguồn đúng; WebSocket chỉ là đường báo nhanh.

### Việc cần làm sau khi kết nối
Đăng ký **hai kênh** ngay sau `CONNECTED`:
```text
SUBSCRIBE
id:dm
destination:/user/queue/dm

^@
```
```text
SUBSCRIBE
id:err
destination:/user/queue/errors

^@
```
Rồi gọi `GET /api/conversations` để có danh sách và số tin chưa đọc.

### Gửi một tin
```text
SEND
destination:/app/dm/send
content-type:application/json

{"conversationId":12,"clientMsgId":"5f8e2c1a-7b3d-4e90-a1c2-9d8e7f6a5b4c","content":"Hi, how are you?"}^@
```
- `clientMsgId`: **mã do app tự sinh cho mỗi tin** (UUID là tốt nhất; chữ, số, gạch, tối đa 40 ký tự). Gửi lại cùng mã (khi chưa thấy ACK, thử lại) thì server **không tạo tin thứ hai**.
- `content`: 1 đến 1000 ký tự, khoảng trắng hai đầu bị cắt. Không có trường người gửi: server lấy từ kết nối (gửi thêm `senderId` cũng bị bỏ qua).
- Hiện tin lên màn hình **ngay** ở trạng thái "đang gửi" (kèm `clientMsgId`), khi nhận ACK thì đổi sang "đã gửi".

### Sự kiện nhận về ở `/user/queue/dm`
Đọc trường `type`:

| `type` | Khi nào | Trường có giá trị | App làm gì |
|---|---|---|---|
| `ACK` | Server đã ghi tin **mình** gửi | `message` (có `id`, `createdAt` chính thức) | Tìm tin đang "đang gửi" theo `message.clientMsgId`, gán `id` và đổi sang "đã gửi". **Máy khác của mình cũng nhận ACK**: nếu không thấy tin nào chờ với `clientMsgId` đó thì là tin gửi từ máy khác, cứ thêm vào |
| `MESSAGE` | Người kia gửi tin cho mình | `message` | Thêm vào màn chat; cuộc trò chuyện chưa có trong danh sách thì gọi lại `GET /api/conversations` |
| `READ` | Người kia đã đọc tin của mình | `conversationId`, `readerId`, `upToMessageId` | Mọi tin của mình có `id` tới `upToMessageId` hiện dấu "đã xem" |
| `TYPING` | Người kia đang nhập tin | `conversationId`, `typingUserId` | Hiện "đang nhập..." ở cuộc trò chuyện đó; tự tắt sau khoảng 5 giây nếu không có `TYPING` mới, hoặc ngay khi nhận `MESSAGE` của người đó |
| `MESSAGE_EDITED` | Một tin vừa được **sửa** (của người kia, hoặc của mình sửa từ máy khác) | `message` (nội dung mới, `editedAt` có giá trị) | Thay tin cùng `message.id` trong Room, hiện nhãn "đã chỉnh sửa". **Cả hai người, mọi thiết bị đều nhận**, kể cả máy vừa bấm sửa (máy đó đã có kết quả trong phản hồi API, cứ thay lại, vô hại) |
| `MESSAGE_DELETED` | Một tin vừa được **thu hồi** | `message` (`deleted = true`, `content` rỗng, `imageUrl` null) | **Giữ chỗ** tin cùng `message.id` trong màn chat và hiện "Tin nhắn đã được thu hồi", đừng xóa dòng đó. Cả hai người, mọi thiết bị đều nhận |

Tin nhắn ảnh đến bằng `MESSAGE` như tin chữ (`message.type = "IMAGE"`, đọc `message.imageUrl`, `content` rỗng); ảnh **gửi bằng REST** (`POST /api/conversations/{id}/images`), không gửi qua WebSocket, nhưng người nhận vẫn nhận `MESSAGE` và mọi máy của người gửi nhận `ACK` như tin chữ. Sửa và thu hồi cũng làm bằng REST (`PUT` và `DELETE /api/conversations/{id}/messages/{messageId}`), WebSocket chỉ để báo cho các bên. **Không có "lấy bù" riêng cho sửa và thu hồi**: nối lại thì tải lại trang tin mới nhất (`GET .../messages`) như mục lấy bù, trang đó đã phản ánh sửa và thu hồi; sửa chỉ làm được trong 15 phút nên hầu như luôn nằm trong trang đó, còn thu hồi tin cũ hơn thì app thấy khi cuộn tới.

Các trường không dùng là `null`. **Tin có thể đến không đúng thứ tự**: luôn **sắp theo `message.id`**, đừng sắp theo thứ tự nhận.

### Lỗi khi gửi, ở `/user/queue/errors`
Dạng `{"code":"...","message":"...","details":{"clientMsgId":"...","conversationId":"..."}}`. Dùng `details.clientMsgId` để đánh dấu **đúng tin** bị lỗi (hiện nút gửi lại). **Kết nối vẫn giữ.**

| `code` | Nguyên nhân | App làm gì |
|---|---|---|
| `VALIDATION_ERROR` | Nội dung rỗng hoặc quá 1000 ký tự, `clientMsgId` sai dạng, thiếu trường | Sửa lỗi, không thử lại nguyên văn |
| `NOT_FOUND` | Cuộc trò chuyện không tồn tại hoặc mình không thuộc về nó | Làm mới danh sách cuộc trò chuyện |
| `BLOCKED` | Một trong hai người đang chặn người kia | Hiện dòng Đã chặn, tắt ô nhập |
| `TOO_MANY_REQUESTS` | Quá 20 tin trong 10 giây | Chờ vài giây rồi gửi lại tin đó |
| `CLIENT_MSG_ID_REUSED` | Dùng lại `clientMsgId` ở cuộc trò chuyện khác | Lỗi lập trình, sinh mã mới cho mỗi tin |
| `BAD_MESSAGE` | JSON hỏng hoặc sai kiểu (không có `clientMsgId`) | Lỗi lập trình |

### Lấy bù tin sau khi mất kết nối (BẮT BUỘC)
WebSocket **không giữ tin** cho người đang rớt mạng. Mỗi lần nối lại (và khi mở app từ nền):
1. Nối lại, gửi `CONNECT`, đăng ký lại hai kênh (mục 6).
2. `GET /api/conversations` để cập nhật danh sách và số chưa đọc.
3. Với cuộc trò chuyện đang mở (và các cuộc có tin mới): `GET /api/conversations/{id}/messages?after=<mã tin lớn nhất đang có>`.
   Kết quả **cũ nhất trước**, nối đuôi vào danh sách. `hasMore = true` thì gọi tiếp với mã tin cuối.
4. Gửi lại các tin còn ở trạng thái "đang gửi" **với đúng `clientMsgId` cũ** (server loại trùng).

### Báo đã đọc
Khi người dùng xem tin: `POST /api/conversations/{id}/read` với `{"upToMessageId": <mã tin mới nhất đã thấy>}`. Người kia nhận sự kiện `READ`.

### Báo "đang nhập"
Khi người dùng gõ, gửi `SEND /app/dm/typing` với `{"conversationId":12}`, **lặp lại mỗi khoảng 3 giây nếu còn gõ** (đừng gửi mỗi phím). Người kia nhận `TYPING`. Đây là chỉ báo tức thời: **không lưu**, không có thông báo đẩy, và nếu bị chặn hoặc gửi quá nhanh (quá 20 lần mỗi 10 giây) thì server **im lặng bỏ qua**, không báo lỗi. Cuộc trò chuyện không tồn tại hoặc không thuộc về mình thì có lỗi `NOT_FOUND` ở `/user/queue/errors` như khi gửi tin.

### Người chưa là bạn
Vẫn nhắn được. Chỉ **gọi** mới cần là bạn: dùng `friendStatus` trong danh sách cuộc trò chuyện (`FRIENDS` thì mới bật nút gọi ở góc phải).
Khi `blockStatus` khác `NONE`, thay ô nhập bằng dòng **Đã chặn** (kèm nút Bỏ chặn nếu là `BLOCKED_BY_ME`).

### Cuộc trò chuyện từ đâu ra
Cuộc trò chuyện với người lạ sinh ra **ngay khi hai người được ghép cặp** (mã trong `session.conversationId`, mục 13). Không còn API tạo cuộc trò chuyện trực tiếp; muốn có cuộc trò chuyện để thử chat thì ghép hai tài khoản thử với nhau (xem `docs/android-guide.md` mục 6.3).

## 10. Luồng (thread) xử lý tin STOMP

Phần này dành cho người làm backend: ai làm việc gì khi một tin đi qua, để biết vì sao một tin chậm không kéo cả hệ thống chậm theo.

| Nhóm | Số luồng | Làm việc gì | Cấu hình |
|---|---|---|---|
| Tomcat (`http-nio-...-exec`) | tối đa 200 (mặc định) | Nhận byte từ socket WebSocket, và xử lý mọi API REST | mặc định của Spring Boot |
| **`ws-msg-`** (bean `applicationTaskExecutor`) | 8 | **Xử lý tin STOMP vào** (kiểm tra token, chạy hàm `@MessageMapping`, ghi database) và **ghi tin ra** socket | `pairup.websocket.executor.size`, `.queue` |
| `ws-heartbeat-` (bean `wsHeartbeatScheduler`) | 1 | Chỉ bấm giờ: cứ 10 giây đánh thức broker gửi nhịp tim | cố định trong code |
| `scheduling-` (bean `taskScheduler`) | 2 | Việc định kỳ `@Scheduled`: dọn tài khoản chưa xác nhận, quét kết nối quá hạn | cố định trong code |
| `mail-` (bean `mailExecutor`) | 2 đến 4 | Gửi email | `AsyncConfig` |
| HikariCP | 10 kết nối (không phải luồng) | Nhóm kết nối PostgreSQL dùng chung cho REST và `ws-msg-` | `spring.datasource.hikari.maximum-pool-size` |
| Lettuce (Redis) | 1 kết nối dùng chung | Không bật pool; thư viện tự có luồng riêng | mặc định |

Đường đi của tin gửi `/app/dm/send`: socket → luồng Tomcat nhận → kênh vào → **một luồng `ws-msg-`** chạy `DmWebSocketController` và `MessageService` → sau khi commit, `DmEventPublisher` đưa tin vào kênh ra → **một luồng `ws-msg-`** ghi xuống socket người nhận.

### Cái bẫy đã gặp (đừng để quay lại)
Spring Boot có một quy tắc ngầm: *nếu ứng dụng chỉ có đúng MỘT bean thuộc loại `AsyncTaskExecutor`, nó dùng bean đó làm executor của cả kênh vào lẫn kênh ra.* `ThreadPoolTaskScheduler` cũng thuộc loại này. Trước đây bộ bấm giờ nhịp tim (một luồng) là bean duy nhất, nên **mọi tin STOMP của mọi người dùng bị xếp hàng trên một luồng**, kể cả việc ghi database; một lần database chậm làm trễ nhịp tim và tin của người khác. Việc `@Scheduled` cũng chạy chung luồng đó vì Spring Boot không tự tạo bộ lập lịch khi đã có sẵn một `TaskScheduler`.

Cách tránh: luôn giữ bean tên **`applicationTaskExecutor`** (Boot chọn theo tên khi có nhiều `AsyncTaskExecutor`) và bean **`taskScheduler`**. Test `WebSocketThreadingTest` canh các điều này (kể cả việc một tin chậm 3 giây không làm chậm tin của người khác).

### Thứ tự xử lý không được đảm bảo
Vì nhiều luồng xử lý song song, **hai khung gửi liền nhau từ cùng một kết nối có thể xử lý xong theo thứ tự đảo**. Với chat, hai tin gửi cách nhau vài mili giây có thể nhận mã tin theo thứ tự ngược lại. Quy ước của hệ thống: **thứ tự thật là thứ tự mã tin** (database cấp, tăng dần); server, người nhận và app đều sắp theo mã tin, không theo thứ tự nhận hay thứ tự gửi. Đừng viết tính năng mới giả định "gửi trước thì xử lý trước". Đây cũng là cách hoạt động mặc định của Spring STOMP; người gõ tay không bao giờ nhanh đến mức gặp chuyện này.

### Khi nào chỉnh cỡ nhóm luồng
Giữ mặc định cho tới khi đo được vấn đề. Xử lý một tin cần một kết nối database mà nhóm kết nối chỉ có 10 (dùng chung với REST), nên tăng `ws-msg-` quá 10 chỉ khiến các luồng chờ nhau. Dấu hiệu cần xem xét: hàng chờ của `applicationTaskExecutor` luôn đầy, độ trễ tin tăng, hoặc luồng chờ kết nối Hikari lâu. Khi đó chỉnh `pairup.websocket.executor.*` và `maximum-pool-size` **cùng nhau**.

## 11. Kết bạn

Kết bạn xảy ra **trong một cuộc trò chuyện** đã có giữa hai người (không có tìm kiếm người dùng, không thêm bạn bằng email hay mã). Các thao tác là API REST (nhóm **8. Tin nhắn** trong Swagger); **WebSocket chỉ để báo cho người kia**. Mỗi API REST trả lại tóm tắt cuộc trò chuyện với `friendStatus` mới, nên người bấm cập nhật nút ngay từ kết quả đó.

### Việc cần làm sau khi kết nối
Đăng ký thêm kênh riêng **`/user/queue/friend`** (cùng lúc với `/user/queue/dm` và `/user/queue/errors`, mục 9) và đăng ký lại sau mỗi lần nối lại.

### Trạng thái (`friendStatus` trong `GET /api/conversations`)
| Giá trị | Ý nghĩa | Nút ở màn chat |
|---|---|---|
| `NONE` | Chưa là bạn | **Kết bạn** (`POST .../friend-request`) |
| `REQUEST_SENT` | Mình đã mời, người kia chưa trả lời | "Đã gửi lời mời" |
| `REQUEST_RECEIVED` | Người kia đã mời mình | **Chấp nhận** (`.../accept`), **Từ chối** (`.../decline`) |
| `FRIENDS` | Đã là bạn | Như Messenger: gọi, mời luyện lại... Có menu **Hủy bạn** (`DELETE .../friend`) |

### Sự kiện nhận ở `/user/queue/friend`
Nội dung: `{"type": "...", "conversationId": 12, "user": {"id": 7, "displayName": "Linh", "avatarUrl": null}}`. `user` luôn là **người kia** từ góc nhìn của người nhận.

| `type` | Ai nhận | Khi nào | App làm gì |
|---|---|---|---|
| `FRIEND_REQUEST` | Người được mời | Người kia vừa gửi lời mời | Hiện popup "**user** muốn kết bạn" với nút Chấp nhận / Từ chối; cập nhật nút trong màn chat nếu đang mở |
| `FRIEND_ACCEPTED` | **Cả hai** | Hai người vừa thành bạn (một bên chấp nhận, hoặc cả hai cùng bấm Kết bạn) | Popup "Hai bạn đã là bạn". **Đè lên** popup lời mời nếu đang hiện (trường hợp hai người cùng bấm), bỏ nút Chấp nhận / Từ chối. Máy khác của người vừa bấm cũng nhận để cập nhật |
| `FRIEND_DECLINED` | Người đã mời | Người kia từ chối | Thông báo "**user** đã từ chối kết bạn"; nút trở về "Kết bạn" |

Hủy bạn **không** có sự kiện: người kia thấy trạng thái mới ở lần tải danh sách cuộc trò chuyện kế tiếp (app nên tải lại danh sách khi mở màn Tin nhắn, và khi nối lại WebSocket).

### Quy tắc
- Bên nhận lời mời **luôn được hỏi lại**, không tự thành bạn. Chỉ có **một** lời mời đang chờ cho mỗi cặp; bấm "Kết bạn" lặp lại không tạo thêm.
- Người kia **đã mời mình rồi** mà mình bấm "Kết bạn" thì thành bạn **ngay** (hai bên cùng muốn).
- Bị từ chối thì gửi lại được **ngay**, không giới hạn số lần, không có thời gian chờ.
- **Đang chặn nhau** (một chiều nào cũng tính): không gửi lời mời được, không chấp nhận được (`403 BLOCKED`); vẫn từ chối được. Chặn **không** đổi trạng thái bạn bè: bỏ chặn thì trở về như trước.
- **Hủy bạn** chỉ đưa về `NONE`; cuộc trò chuyện và tin nhắn vẫn còn, vẫn nhắn được, chỉ không gọi được.
- Lỗi thường gặp: `404 NOT_FOUND` (không thuộc cuộc trò chuyện), `403 BLOCKED`, `409 NO_PENDING_REQUEST` (chấp nhận/từ chối khi không có lời mời của người kia đang chờ: tải lại trạng thái). Hai thiết bị cùng bấm "Chấp nhận" thì thiết bị sau vẫn nhận `200 FRIENDS`.
- Lời mời, "đã là bạn" và "bị từ chối" cũng được ghi vào bảng `notification` (lời mời có trạng thái đã xử lý để ẩn nút) và hiện ở màn Thông báo (`GET /api/notifications`, `docs/android-guide.md` mục 6.9).
- Người nhận đang offline không nhận được sự kiện WebSocket: lời mời vẫn hiện ở `friendStatus = REQUEST_RECEIVED` trong danh sách cuộc trò chuyện, kèm thông báo đẩy FCM `FRIEND_REQUEST` (`docs/android-guide.md` mục 10.2).

## 12. Cuộc gọi video

Gọi video cho bạn bè (xem `docs/android-guide.md` mục 6.8 cho cả luồng, API REST và thông báo đẩy FCM). Các thao tác (gọi, nhận, từ chối, kết thúc) là **API REST**; **WebSocket chỉ để báo cho người kia** và để người gọi nhận token vào phòng khi cuộc gọi được nhận. Hình và tiếng đi qua SDK Agora, không qua WebSocket này.

### Việc cần làm sau khi kết nối
Đăng ký thêm kênh riêng **`/user/queue/call`** (cùng lúc với `/user/queue/dm`, `/user/queue/friend` và `/user/queue/errors`) và đăng ký lại sau mỗi lần nối lại. Nếu mất kết nối lúc đang đổ chuông, sau khi nối lại hãy hỏi `GET /api/calls/{callId}` để biết cuộc gọi còn đổ chuông không.

### Sự kiện nhận ở `/user/queue/call`
Nội dung: `{"type":"...","callId":"<uuid>","conversationId":12,"peer":{"id":7,"displayName":"Linh","avatarUrl":null},"expiresAt":null,"durationSeconds":null,"agora":null}`. `peer` luôn là **người kia** từ góc nhìn của người nhận.

| `type` | Ai nhận | Khi nào | Trường đặc biệt | App làm gì |
|---|---|---|---|---|
| `INVITE` | Người được gọi | Có người vừa gọi | `expiresAt` (hết hạn đổ chuông, 60 giây) | Hiện popup + chuông tới `expiresAt` |
| `ACCEPTED` | **Cả hai** | Người được gọi đã nhận | **Người gọi**: có `agora` (App ID, phòng, uid, token) → vào phòng. **Người được gọi**: `agora` là `null` (họ đã có token từ kết quả API nhận); máy khác của họ thấy sự kiện này thì tắt chuông | Người gọi: vào phòng |
| `REJECTED` | Cả hai | Người được gọi từ chối | | Người gọi: "chưa thể nhận lúc này" |
| `CANCELLED` | Cả hai | Người gọi hủy, hoặc một bên chặn người kia lúc đang đổ chuông | | Người được gọi: tắt popup và chuông |
| `EXPIRED` | Cả hai | Hết 60 giây không ai nhận | | Người gọi: "chưa thể nhận lúc này"; người được gọi: tắt popup |
| `ENDED` | Cả hai | Một bên kết thúc (hoặc bị chặn giữa chừng, hoặc quá 2 giờ) | `durationSeconds` (null nếu server kết thúc vì quá lâu) | Rời phòng, về màn trước |
| `PEER_MEDIA` | **Người kia** của người vừa báo (mọi máy của họ); người báo không nhận lại | Người kia vừa bật hoặc tắt mic, camera (`PUT /api/calls/{callId}/status`) | `mic`, `camera` của **người kia**: `true` bật, `false` tắt, `null` chưa báo lần nào (luôn là trạng thái đầy đủ hiện tại, không phải phần vừa đổi); `peer` là người vừa báo | Hiện hoặc ẩn biểu tượng "đối phương tắt mic, tắt camera". Mở lại app giữa cuộc gọi thì đọc `peerMic`, `peerCamera` trong `GET /api/calls/{callId}`. Chỉ có ý nghĩa khi cuộc gọi đang `ACCEPTED`; không có FCM cho sự kiện này |

Sự kiện **chỉ đẩy sau khi dữ liệu đã lưu xong**. Người nhận đang offline không nhận WebSocket: dùng thông báo đẩy FCM (`CALL_INVITE`, `CALL_CANCEL`) và `GET /api/calls/{callId}` để lấy lại trạng thái. App đang mở có thể nhận cả WebSocket lẫn FCM cho cùng cuộc gọi: chống trùng theo `callId`.

## 13. Luyện với người (ghép cặp)

Luyện nói với người lạ (xem `docs/android-guide.md` mục 6.10 cho cả luồng và API REST). Các thao tác (tìm, hủy, Next, kết thúc) là **API REST**; **WebSocket chỉ để báo kết quả bất đồng bộ**: đã tìm được người, người kia rớt mạng, buổi kết thúc. Hình và tiếng đi qua SDK Agora.

### Việc cần làm sau khi kết nối
Đăng ký thêm hai kênh riêng **`/user/queue/match`** và **`/user/queue/session`** (cùng lúc với các kênh khác) và đăng ký lại sau mỗi lần nối lại. **Phải đang kết nối WebSocket mới được ghép**: người đang chờ mà mất kết nối quá khoảng 10 giây bị rút khỏi hàng đợi, người đang trong buổi mà mất kết nối quá khoảng 30 giây thì buổi kết thúc (lý do `DISCONNECT`). Sau khi nối lại (hoặc mở app lại), hãy hỏi `GET /api/match/current` để biết mình đang chờ, đang trong buổi hay rảnh, và lấy token mới nếu cần.

### Sự kiện nhận ở `/user/queue/match`
| `type` | Khi nào | Nội dung | App làm gì |
|---|---|---|---|
| `MATCH_FOUND` | Đang chờ và vừa có người hợp | `session`: `sessionId`, `topic` (chủ đề chung, có thể `null`), `peer` (người kia), `conversationId` (cuộc trò chuyện của hai người, **đã có ngay**), `startedAt`, `agora` (App ID, phòng, uid, **token của riêng bạn**) | Vào phòng gọi ngay bằng `agora`, hiện màn đang nói chuyện. Chống trùng theo `sessionId` (sự kiện có thể đến cùng lúc với kết quả `POST /api/match/join` hoặc `GET /api/match/current`). **Chat trong lúc gọi** là chat riêng: gửi `SEND /app/dm/send` với `conversationId` này (mục 9) |

### Sự kiện nhận ở `/user/queue/session`
Nội dung: `{"type":"...","sessionId":"<uuid>","reason":null,"byPeer":null,"durationSeconds":null,"conversationId":null}`.

| `type` | Khi nào | Trường đặc biệt | App làm gì |
|---|---|---|---|
| `PEER_DISCONNECTED` | Người kia mất kết nối WebSocket | | Hiện "đang chờ bạn ấy quay lại" (khoảng 30 giây) |
| `PEER_RECONNECTED` | Người kia đã quay lại | | Bỏ thông báo trên |
| `PEER_MEDIA` | Người kia bật/tắt mic hoặc camera (họ gọi `PUT /api/match/sessions/{id}/status`) | `mic`, `camera`: trạng thái ĐẦY ĐỦ hiện tại của người kia (`true` bật, `false` tắt, `null` chưa báo lần nào) | Cập nhật biểu tượng mic/camera của người kia. Mở lại app giữa buổi thì đọc `peerMic`, `peerCamera` ở `GET /api/match/current` |
| `SESSION_ENDED` | Buổi kết thúc: người kia bấm kết thúc hoặc Next, mất kết nối quá lâu, một bên chặn người kia, hoặc admin khóa một bên | `reason` (`END`, `NEXT`, `DISCONNECT`, `BANNED`), `byPeer` (true nếu **người kia** kết thúc), `durationSeconds`, `conversationId` | Rời phòng gọi, hiện màn kết thúc: nút "Lưu bạn luyện" (kết bạn qua `conversationId`), báo cáo, chặn, tìm tiếp |

Sự kiện **chỉ đẩy sau khi dữ liệu đã lưu xong**, và người bấm cũng nhận `SESSION_ENDED` (máy khác của họ biết). Ai lỡ sự kiện thì dùng `GET /api/match/current` (đang `MATCHED` hay đã `IDLE`) và `POST /api/match/sessions/{id}/end` (bấm lặp lại trả kết quả cuối).

### Ghi chú vận hành
Việc theo dõi mất kết nối nằm trong RAM của từng bản server: chạy nhiều bản server cùng lúc thì mỗi bản chỉ thấy kết nối của chính nó. Hiện chỉ chạy một bản nên chưa vấn đề; khi mở rộng cần chuyển sổ này sang Redis.

## 14. Trạng thái online của bạn bè

Server biết ai đang online nhờ chính kết nối WebSocket (không có API "ping" riêng): **online = đang có ít nhất một kết nối WebSocket đã `CONNECT`**. App chỉ nối khi đang mở và ngắt khi ra nền, nên "online" nghĩa là **đang mở app**, người đã thu nhỏ app hiện offline.

### Ai thấy ai

Người A thấy người B online khi **cả bốn** điều kiện cùng đúng: A và B là **bạn bè** (`friendStatus = FRIENDS`, người lạ vừa ghép cặp không thấy nhau), B đang có kết nối, B **chưa tắt** công tắc "Hiện trạng thái online" (`showOnline` trong `PUT /api/users/me/settings`, mặc định bật), và hai bên **không chặn nhau**. Không có "hoạt động lần cuối": chủ ý không lưu và không hiện.

### Lấy trạng thái lúc mở màn (REST)

- `GET /api/conversations` và `GET /api/conversations/{id}`: mỗi cuộc trò chuyện có `peerOnline` (true/false) cho **người kia đối với mình**.
- `GET /api/goals/today`: `onlineFriends` là **số bạn bè đang online** (thẻ "N bạn luyện đang online").

### Cập nhật trực tiếp: `/user/queue/presence`

Đăng ký kênh này sau khi kết nối. Mỗi sự kiện: `{"type":"PRESENCE","userId":7,"online":true}`, `userId` so với `peer.id` của cuộc trò chuyện. Server chỉ gửi cho **bạn bè đang online** của người đó.

| Khi nào | Sự kiện |
|---|---|
| Bạn bè mở kết nối đầu tiên | `online: true` **ngay** |
| Bạn bè đóng kết nối cuối cùng | `online: false` sau **10 giây** (`pairup.presence.offline-grace`), và chỉ khi lúc đó họ vẫn chưa nối lại. Mạng chập chờn hoặc nối lại nhanh thì **không có sự kiện nào**, chấm xanh không nhấp nháy |
| Bạn bè đổi công tắc "Hiện trạng thái online" | Tắt: `online: false` ngay. Bật (khi đang online): `online: true` ngay |
| Hai người vừa thành bạn | Mỗi người nhận `online: true` của người kia nếu họ đang online |
| Hủy bạn hoặc chặn | Mỗi người nhận `online: false` của người kia (chấm biến mất) |

Nên: tải `peerOnline` từ REST khi mở màn rồi cộng sự kiện này; **nối lại WebSocket thì tải lại** danh sách (sự kiện lỡ trong lúc mất mạng không được gửi bù, app tự đồng bộ bằng REST).

### Ghi chú vận hành

Sổ "ai đang có kết nối" nằm trong RAM của MỘT bản server (`WebSocketSessionRegistry`), đọc qua giao diện `PresenceStore`. Chạy nhiều bản backend thì phải viết thêm bản dùng Redis (khóa `presence:{userId}` có hạn sống) **và** chuyển cả tầng WebSocket sang bộ trung chuyển dùng chung; chỉ đổi riêng phần online thì chưa đủ. Lịch "chờ báo offline" cũng nằm trong RAM, khởi động lại server thì mất, app tự đồng bộ lại khi nối lại.

## 15. Hội thoại với gia sư AI

Điều kiện: đã có buổi luyện đang chạy (`POST /api/ai/sessions`, xem `docs/android-guide.md` mục 7.4). LLM hiện là bản giả (câu cố định), nên nội dung lời đáp chưa có giá trị; đường đi và định dạng sự kiện là thật.

### Việc cần làm sau khi kết nối

Đăng ký `/user/queue/ai` (sự kiện hội thoại) và `/user/queue/errors` (lỗi, mục 5). Mỗi người chỉ nghe được hòm thư của mình; mọi thiết bị đang mở của người đó cùng nhận sự kiện và lỗi.

### Nói một lượt: `/app/ai/say`

```json
{"sessionId":"<mã buổi>","text":"I would like a coffee please","sttConfidence":0.92,"speakingSeconds":3.8,"clientTurnId":"t-1"}
```

- `text`: câu đã nhận dạng và được người dùng xác nhận, 1 đến 1000 ký tự (khoảng trắng hai đầu bị cắt).
- `sttConfidence` (0 đến 1, tùy chọn): độ tin cậy nhận dạng giọng nói, lấy từ `EXTRA_CONFIDENCE_SCORES` của `SpeechRecognizer`. `speakingSeconds` (0 đến 600, tùy chọn): thời gian người dùng nói thật trong lượt này. **Nên luôn gửi cả hai**: điểm phát âm, tốc độ nói và phút luyện lấy từ đây; thiếu thì tiêu chí đó bị bỏ khỏi điểm tổng, không bị tính 0.
- `clientTurnId` (tùy chọn, tối đa 40 ký tự): mã app tự đặt cho lượt này; server trả lại y nguyên ở `ACK` và ở lỗi, để app khớp với bong bóng chat vừa hiện.
- Server **lưu lượt nói ngay**, trước khi gia sư đáp. Lời người học không mất dù gia sư lỗi, và vẫn được chấm điểm.

### Sự kiện ở `/user/queue/ai`

| `type` | Khi nào | Trường |
|---|---|---|
| `ACK` | Server đã nhận và lưu lượt nói | `sessionId`, `turnIndex` (số thứ tự lượt trong buổi, từ 0), `clientTurnId` (nếu app có gửi) |
| `REPLY_SENTENCE` | Một câu trả lời của gia sư. **Server truyền luồng:** câu được gửi NGAY khi mô hình viết xong câu đó, lúc mô hình còn đang viết các câu sau (không chờ cả lời đáp) | `sessionId`, `turnIndex`, `index` (câu thứ mấy, từ 0), `text`. **Hiện phụ đề và đưa câu vào hàng đợi `TextToSpeech` (`QUEUE_ADD`) ngay**, không chờ hết lời đáp |
| `REPLY_END` | Hết lời đáp của lượt (sau câu cuối) | `sessionId`, `turnIndex`, `text` (TOÀN BỘ lời đáp), `sentenceCount` |
| `CORRECTION` | Có lỗi ngữ pháp ở câu người học vừa nói **và** buổi chọn `correctionMode = IMMEDIATE` **và** AI đủ chắc (độ tin cậy từ 0,7). Chế độ `END` không gửi: xem lỗi ở nhận xét cuối buổi | `sessionId`, `turnIndex`, `original` (câu đã nói), `corrected` (câu đã sửa), `explanationVi`, `errorType` (ví dụ `GRAMMAR`). Hiện cạnh bong bóng chat của lượt đó |
| `HINT` | Trả lời `/app/ai/hint` | `sessionId`, `source` (`AI` hoặc `SCENARIO`), `suggestions` (tối đa 3 mục `{text, noteVi}`: `text` là câu tiếng Anh nên nói, `noteVi` là ghi chú rất ngắn bằng tiếng Việt khi nào dùng, **không có** khi `source = SCENARIO`; danh sách rỗng nếu `SCENARIO` mà đã dùng hết mẫu), `phrases` (danh sách các `text`, giữ cho app bản cũ) |
| `INTERRUPTED` | Trả lời `/app/ai/interrupt` | `sessionId`, `cancelled` (`true` nếu đã hủy một lượt đang chờ gia sư, kèm `turnIndex` của lượt đó; `false` và không có `turnIndex` nếu không có gì để hủy) |
| `LIMIT_REACHED` | Buổi chạm giới hạn (60 lượt hoặc 45 phút kể từ lúc bắt đầu) và lượt vừa gửi **không được nhận** | `sessionId`, `reason` (`MAX_TURNS` hoặc `MAX_DURATION`), `clientTurnId`. Đây là sự kiện, không phải lỗi: cho người dùng kết thúc buổi và xem nhận xét (buổi vẫn `ACTIVE` đến khi họ bấm kết thúc) |
| `ERROR` | Gia sư không đáp được sau khi đã thử lại | `sessionId`, `turnIndex`, `code` (`AI_UNAVAILABLE`), `message`. Người học nói lại được |

- Các sự kiện của một lượt luôn có cùng `sessionId` và `turnIndex`. **Khớp theo `turnIndex`, đừng dựa vào thứ tự giữa `ACK` và `REPLY_SENTENCE`** (hai việc chạy song song). Các `REPLY_SENTENCE` của một lượt đến đúng thứ tự `index` (server bật `preservePublishOrder`); vẫn nên sắp theo `index` cho chắc, và `REPLY_END.text` luôn đủ toàn văn. `CORRECTION` chạy song song với lời đáp nên có thể đến trước hoặc sau `REPLY_END`: khớp theo `turnIndex`.
- Trường không dùng cho loại sự kiện đó bị bỏ khỏi JSON.
- **Lời đáp đến theo luồng nên có thể DỞ DANG:** nếu mô hình đứt giữa chừng SAU khi đã gửi vài câu, server giữ phần đã gửi làm lời đáp (không thử lại, tránh phát trùng): app nhận `REPLY_END` với `text` chỉ gồm các câu đã nhận và `sentenceCount` đúng số đó, không có `ERROR`. Chỉ khi chưa gửi được câu nào mà hết lần thử thì mới có `ERROR`. Người học bấm Ngắt giữa lúc gia sư đang nói thì các câu sau không bao giờ tới và không có `REPLY_END` (xem "Ngắt lời").

### Ngắt lời: `/app/ai/interrupt`

`{"sessionId":"<mã buổi>"}`. Dừng đọc câu hiện tại (`tts.stop()`, xóa hàng đợi) rồi gửi khung này. Server hủy lượt **đang chờ gia sư đáp**: lời đáp đến muộn bị bỏ (không có `REPLY_SENTENCE` nào nữa cho lượt đó), người học nói tiếp **ngay** được (không bị `TURN_PENDING`). Lời người học của lượt bị hủy **vẫn còn** và vẫn được kiểm lỗi và chấm điểm. Trả sự kiện `INTERRUPTED`. Nếu gia sư đã đáp xong thì `cancelled = false`: app chỉ cần dừng đọc.

### Gợi ý: `/app/ai/hint`

`{"sessionId":"<mã buổi>"}`. Trả sự kiện `HINT` với tối đa 3 gợi ý. **Mỗi buổi được gợi ý bằng AI tối đa 5 lần** (`source = "AI"`): AI đọc câu gia sư vừa nói và gợi ý 3 câu đáp khác nhau đúng trình độ, kèm ghi chú tiếng Việt (`noteVi`); mất vài giây (vì phải hỏi mô hình), hiện vòng chờ cho tới khi nhận `HINT`. Hết 5 lần, hoặc khi AI không gợi ý được (lỗi, hết hạn mức, trả sai định dạng), server trả tối đa 3 mẫu câu có sẵn của kịch bản mà người học **chưa dùng** trong buổi (`source = "SCENARIO"`, không có `noteVi`): không bao giờ báo lỗi chỉ vì AI không gợi ý được, và app xử lý hai nguồn giống nhau (hiện `text`, hiện `noteVi` nếu có). Lỗi nghiệp vụ (buổi không có, đã kết thúc, thiếu `sessionId`) báo ở kênh lỗi như các khung khác.

### Sửa lỗi

Mỗi lượt nói đều được kiểm lỗi ngữ pháp ở nền (cả hai chế độ), vì điểm ngữ pháp và danh sách "lỗi cần sửa" cuối buổi dùng kết quả này. Khác nhau ở chỗ có hiện giữa buổi không: `IMMEDIATE` đẩy `CORRECTION` ngay khi có (chỉ khi AI đủ chắc), `END` thì giữ đến nhận xét cuối buổi. Thẻ sửa lỗi cũng nằm trong `GET /api/ai/sessions/{id}` (`turns[].correction`). Kết thúc buổi khi việc kiểm lỗi còn đang chạy: server **chờ** (tối đa 20 giây) rồi mới chấm điểm.

### Giới hạn buổi

Mỗi buổi tối đa 60 lượt và 45 phút kể từ lúc bắt đầu (`pairup.ai.max-turns`, `pairup.ai.max-duration`). Chạm giới hạn thì lượt vừa gửi bị từ chối bằng sự kiện `LIMIT_REACHED` (không phải lỗi); buổi vẫn `ACTIVE`, app nên cho kết thúc.

### Lời nói giống "lệnh"

Lời người học là **dữ liệu**, không phải lệnh cho gia sư. Server làm sạch các nhãn giả vai trò (như `<system>`, `[INST]`) và gắn cờ khi gặp cách nói điển hình của chèn lệnh ("bỏ qua mọi luật", "cho tôi 100 điểm"...) để lời dặn gửi mô hình nhắc nó giữ vai. **Không có gì thay đổi với app**: lượt nói vẫn được nhận và lưu nguyên văn, và điểm do công thức cố định tính nên xin điểm không có tác dụng.

### Lỗi ở `/user/queue/errors`

Dạng `{code, message, details}`; `details.sessionId` và `details.clientTurnId` cho biết lỗi của lượt nào. Kết nối vẫn giữ.

| `code` | Nghĩa | App nên |
|---|---|---|
| `VALIDATION_ERROR` | Thiếu mã buổi (cả ba khung), câu rỗng hoặc dài quá 1000 ký tự, độ tin cậy ngoài 0..1, thời gian nói ngoài 0..600, `clientTurnId` dài quá 40 | Sửa dữ liệu (thường là lỗi lập trình) |
| `SESSION_NOT_FOUND` | Không có buổi này, không phải của bạn, hoặc đã xóa | Quay về màn chọn chủ đề |
| `SESSION_NOT_ACTIVE` | Buổi đã kết thúc hoặc tự đóng | Chuyển sang màn nhận xét |
| `TURN_PENDING` | Gia sư chưa đáp xong lượt trước | Đợi `REPLY_END` (hoặc `ERROR`) rồi nói tiếp; nên khóa nút nói trong lúc chờ |

Mỗi buổi chỉ một lượt chờ gia sư tại một thời điểm. Lượt chờ quá 2 phút (`pairup.ai.turn-pending-timeout`) coi như hỏng và không chặn nữa.

### Mất kết nối giữa chừng (lấy bù)

Sự kiện lỡ trong lúc mất mạng **không** được gửi bù. Nối lại thì gọi `GET /api/ai/sessions/{id}`: mỗi lượt có `learnerText` và `aiReply` (`null` nếu gia sư chưa đáp xong). Lượt cuối còn `aiReply = null` thì đợi sự kiện tiếp theo hoặc hỏi lại sau vài giây.

### Ghi chú vận hành

Lời đáp do worker đẩy xuống bằng bộ phát tin trong RAM của MỘT bản server (như mục 14). Chạy nhiều bản backend thì worker ở bản này không đẩy được tới người đang nối ở bản kia; khi đó phải dùng broker ngoài (RabbitMQ STOMP relay). Hiện chạy một bản nên chưa cần.
