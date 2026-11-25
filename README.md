# pairup
PairUp - Ứng dụng luyện nói tiếng anh cho người Việt (Android + Spring Boot)

| Thư mục | Nội dung |
|---|---|
| `android/` | Ứng dụng Android (Java). Hướng dẫn ghép nối: [docs/android-guide.md](docs/android-guide.md) |
| `backend/` | Spring Boot (PostgreSQL, Redis, Flyway). Swagger: `http://localhost:8080/swagger-ui.html` |
| `admin-web/` | Web admin (React). Xem [docs/admin-web.md](docs/admin-web.md) |
| `ml-service/` | Bộ phân loại tin nhắn độc hại (Python, FastAPI) cho báo cáo; gợi ý điểm cho admin. Xem [docs/ml-service.md](docs/ml-service.md) |
| `deploy/` | Docker Compose chạy trọn bộ: `docker compose -f deploy/docker-compose.yml up -d --build` (thử trên máy); bản chạy thật xem [docs/deploy.md](docs/deploy.md) |
| `docs/` | [android-guide.md](docs/android-guide.md) (app gọi API nào, đã nối đến đâu), [websocket.md](docs/websocket.md) (kênh thời gian thực), [messaging.md](docs/messaging.md) (RabbitMQ và hộp thư đi cho việc nền), [admin-web.md](docs/admin-web.md), [ml-service.md](docs/ml-service.md), `swagger.json` (bản chụp API; bản đang chạy luôn đúng hơn) |

---

# Chạy thử như ứng dụng thật (dành cho người chấm bài)

Hệ thống đang chạy thật trên Azure tại **https://pairup.indonesiacentral.cloudapp.azure.com** (backend, web admin, cơ sở dữ liệu, hàng đợi, bộ chấm điểm độc hại). App Android trong repo đã **trỏ sẵn** tới địa chỉ này, nên **không cần cài backend** trên máy của bạn. Làm theo các bước dưới đây theo đúng thứ tự, mỗi khối lệnh có thể sao chép nguyên.

> Máy chủ Azure chỉ bật trong thời gian chấm bài (máy thuê theo giờ). Nếu bước 0 báo không kết nối được, vui lòng báo sinh viên bật máy chủ, hoặc dùng **Cách C** ở cuối (chạy toàn bộ trên máy bạn bằng Docker, không cần Azure).

## Cần có

| Cần | Dùng để | Ghi chú |
|---|---|---|
| Git | Lấy mã nguồn | |
| Android Studio (bản mới) | Dựng và chạy app | Đã kèm sẵn JDK, không cần cài Java riêng. Lần đầu mở nó tự tải Android SDK còn thiếu |
| Điện thoại Android 8.0 trở lên **hoặc** máy ảo | Chạy app | Khuyến nghị điện thoại thật nếu muốn thử micro, camera, thông báo. Máy ảo vẫn đăng nhập và dùng được hầu hết chức năng |
| Trình duyệt, Internet | Web admin | Không cần cài gì thêm |

Không cần Docker, Java, Node hay Python cho Cách A và Cách B.

## Bước 0. Kiểm tra máy chủ đang chạy

Mở trình duyệt vào **https://pairup.indonesiacentral.cloudapp.azure.com/** : thấy trang đăng nhập web admin có ổ khóa hợp lệ là máy chủ đang chạy. Hoặc dùng dòng lệnh, kết quả phải là `401` (chưa đăng nhập nhưng máy chủ có trả lời):

Windows PowerShell:

```powershell
curl.exe -s -o NUL -w "%{http_code}" https://pairup.indonesiacentral.cloudapp.azure.com/api/topics
```

macOS / Linux:

```bash
curl -s -o /dev/null -w "%{http_code}\n" https://pairup.indonesiacentral.cloudapp.azure.com/api/topics
```

## Bước 1. Lấy mã nguồn

```bash
git clone https://github.com/BwocBao/pairup.git
```

```bash
cd pairup
```

(Repo ở chế độ riêng tư: tài khoản GitHub của bạn phải được cấp quyền truy cập. Nếu chưa, nhờ sinh viên thêm bạn vào danh sách cộng tác viên.)

## Bước 2. Chạy ứng dụng Android (mobile)

### Cách A. Android Studio (khuyến nghị)

1. Mở Android Studio, chọn **Open**, chọn thư mục **`pairup/android`** (không phải thư mục gốc `pairup`).
2. Đợi **Gradle Sync** xong (lần đầu vài phút vì tải thư viện). Nếu báo thiếu Android SDK, bấm liên kết **Install** mà Android Studio đưa ra.
3. Chọn thiết bị ở thanh trên: điện thoại thật (bật **Gỡ lỗi USB** trong Tùy chọn nhà phát triển, cắm cáp, bấm **Cho phép** trên điện thoại) hoặc một máy ảo (**Device Manager** → **Create device**, chọn Pixel, Android 14 trở lên).
4. Bấm nút **Run ▶**. App mở ra màn đăng nhập.

Không cần sửa gì thêm: file `android/gradle.properties` đã đặt sẵn `pairup.apiBaseUrl=https://pairup.indonesiacentral.cloudapp.azure.com/`.

### Cách B. Dòng lệnh (cho ai đã có Android SDK và JDK 17 trở lên)

Windows PowerShell:

```powershell
cd android
```

```powershell
.\gradlew.bat assembleDebug
```

macOS / Linux:

```bash
cd android && ./gradlew assembleDebug
```

File cài đặt nằm ở `android/app/build/outputs/apk/debug/app-debug.apk`. Cài lên điện thoại đã bật Gỡ lỗi USB (hoặc máy ảo đang chạy), chạy trong thư mục `android`:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Đăng nhập thử app

Chọn một trong hai:

- **Tài khoản mẫu** (đăng nhập ngay, đã có sẵn bạn bè, tin nhắn, dữ liệu tiến bộ). Mật khẩu chung `Demo1234`:

| Email | Trình độ | Ghi chú |
|---|---|---|
| `an@pairup.test` | B1 | Có bạn là `binh` và `linh`; `hana` đang chờ An chấp nhận kết bạn; chuỗi 6 ngày luyện |
| `binh@pairup.test` | B1 | Bạn của An, có sẵn đoạn chat |
| `hana@pairup.test` | B1 | Đã gửi lời mời kết bạn tới An |
| `linh@pairup.test` | A1 | Bạn của An, có một cuộc gọi lỡ |
| `minh@pairup.test` | C1 | Chưa là bạn của An (để thử nút Kết bạn) |

- **Tạo tài khoản mới**: bấm **Tạo tài khoản mới**, điền 3 bước, rồi nhập **mã 6 số gửi qua email** (dùng email thật của bạn, kiểm tra cả thư rác). Mỗi email chỉ xin mã vài lần mỗi giờ.

### Thử các chức năng cần hai người (ghép cặp, gọi video, chat)

Chạy app trên **hai thiết bị** (điện thoại thật và máy ảo, hoặc hai điện thoại), đăng nhập **hai tài khoản mẫu khác nhau**, ví dụ `an@pairup.test` và `binh@pairup.test` (nhắn tin, gọi video giữa bạn bè). Muốn thử ghép cặp ngẫu nhiên: ở **cả hai** máy bấm nút **+** (giữa thanh dưới) → chọn **Cùng bậc** → **Tìm bạn luyện**; hai máy được ghép với nhau trong vài giây. Mỗi cặp tài khoản chỉ ghép được **một lần** (máy chủ không ghép lại hai người đã từng luyện chung), nên mỗi lần thử nên chọn một cặp khác: (`an`, `binh`), (`an`, `hana`), (`binh`, `hana`).

## Bước 3. Chạy web admin

Web admin do chính máy chủ Azure phục vụ, **không cần cài gì**: mở trình duyệt vào

**https://pairup.indonesiacentral.cloudapp.azure.com/**

và đăng nhập bằng tài khoản quản trị viên:

| | |
|---|---|
| Email | `<điền email admin demo>` |
| Mật khẩu | `<điền mật khẩu admin demo>` |

Các trang: **Tổng quan** (số liệu tức thời, biểu đồ theo ngày và theo giờ, ghép cặp, an toàn), **Người dùng** (tìm, xem, khóa/mở khóa), **Báo cáo** (hàng chờ ưu tiên, đọc đoạn chat, gợi ý điểm độc hại của AI, xác nhận hoặc bỏ qua, chấm lại), **Phiên**, **Nhật ký** thao tác, **Góp ý**, **Chủ đề** và **Kịch bản AI** (thêm, sửa, ẩn), **Gia sư AI** (số liệu), **Hệ thống** (sức khỏe máy chủ, hàng đợi việc nền). Chi tiết ở [docs/admin-web.md](docs/admin-web.md).

> Web admin chỉ chạy được khi mở **cùng địa chỉ với máy chủ** (cookie đăng nhập đặt chế độ `SameSite=Strict` để chống tấn công giả mạo yêu cầu). Vì vậy dùng địa chỉ Azure ở trên, hoặc dùng **Cách C** bên dưới để chạy trên máy bạn. Chạy riêng `npm run dev` rồi gọi sang máy chủ khác sẽ không đăng nhập được.

## Bước 4. Xem tài liệu API (Swagger)

Swagger **tắt mặc định** trên máy chủ Azure (không để lộ danh sách API cho người lạ). Khi cần xem, sinh viên bật tạm; địa chỉ là:

**https://pairup.indonesiacentral.cloudapp.azure.com/swagger-ui.html**

Cách dùng: gọi `POST /api/auth/login` (ví dụ `an@pairup.test` / `Demo1234`), sao chép `accessToken`, bấm nút **Authorize** (ổ khóa), dán token (không gõ chữ `Bearer`), rồi thử các API có ổ khóa. Bản chụp tài liệu API luôn có sẵn trong repo: [docs/swagger.json](docs/swagger.json) (mở bằng [editor.swagger.io](https://editor.swagger.io)).

## Cách C. Chạy toàn bộ trên máy của bạn, không cần Azure

Dùng khi máy chủ Azure đang tắt, hoặc muốn tự chạy bản sao hoàn chỉnh. Cần **Docker Desktop** (đang chạy). Ở thư mục gốc `pairup`:

```bash
docker compose -f deploy/docker-compose.yml up -d --build
```

Lần đầu mất vài phút (dựng ảnh, tải thư viện). Xong thì có:

| Thành phần | Địa chỉ | Tài khoản |
|---|---|---|
| Web admin | http://localhost:8081 | `admin@pairup.test` / `Admin1234` |
| Swagger (API) | http://localhost:8080/swagger-ui.html | tài khoản mẫu bên trên (`Demo1234`) |
| Backend | http://localhost:8080 | |

Chế độ này tự nạp tài khoản mẫu như bảng ở Bước 2, gia sư AI trả lời bằng **câu giả cố định** (không cần khóa Gemini), mã xác nhận email **in ra log** thay vì gửi thư thật:

Windows PowerShell:

```powershell
docker compose -f deploy/docker-compose.yml logs backend | Select-String MAIL-LOG
```

macOS / Linux:

```bash
docker compose -f deploy/docker-compose.yml logs backend | grep MAIL-LOG
```

Dựng app trỏ về máy bạn (máy ảo Android gọi máy tính qua `10.0.2.2`; điện thoại thật cùng Wi-Fi thì thay bằng `http://<IP-máy-tính>:8080/`):

Windows PowerShell:

```powershell
cd android; .\gradlew.bat assembleDebug "-Ppairup.apiBaseUrl=http://10.0.2.2:8080/"
```

macOS / Linux:

```bash
cd android && ./gradlew assembleDebug -Ppairup.apiBaseUrl=http://10.0.2.2:8080/
```

Tắt (giữ dữ liệu) hoặc xóa sạch:

```bash
docker compose -f deploy/docker-compose.yml stop
```

```bash
docker compose -f deploy/docker-compose.yml down -v
```

## Lỗi thường gặp

| Hiện tượng | Nguyên nhân và cách xử lý |
|---|---|
| App báo không kết nối được máy chủ | Máy chủ Azure đang tắt hoặc máy không có Internet: làm lại Bước 0. Nếu đã chạy Cách C thì phải dựng lại app với `-Ppairup.apiBaseUrl=http://10.0.2.2:8080/` |
| Gradle Sync báo thiếu Android SDK, hoặc báo phiên bản `JAVA_HOME` | Dùng Android Studio (nó có JDK kèm theo) và bấm **Install** cho SDK còn thiếu. Dòng lệnh cần JDK 17 trở lên |
| Báo `429 Too Many Requests` | Gọi quá nhanh hoặc xin mã email quá nhiều lần trong một giờ: đợi vài phút rồi thử lại |
| Không nhận được mã xác nhận email | Kiểm tra thư rác. Hoặc dùng tài khoản mẫu (đăng nhập ngay, không cần mã) |
| Hai máy không ghép được với nhau | Hai tài khoản đã từng ghép với nhau (mỗi cặp chỉ một lần): đổi sang cặp khác. Hai máy phải chọn mức trình độ chấp nhận có điểm chung |
| Máy ảo không nghe/nói được | Máy ảo cần bật micro: **Extended controls** (dấu `...`) → **Microphone** → bật **Virtual microphone uses host audio input**. Hoặc dùng điện thoại thật |
| Web admin báo hết phiên, đăng nhập mãi không vào | Mở đúng địa chỉ Azure (hoặc `http://localhost:8081` của Cách C), không mở bản `npm run dev` |
