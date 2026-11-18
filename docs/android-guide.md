# PairUp: Hướng dẫn cho người làm app Android

Tài liệu này dành cho bạn làm **Android (Java)**. Nó nói cho bạn biết: dùng **thư viện** nào, từng **màn hình** gọi API / WebSocket nào,
luồng của từng chức năng, xử lý lỗi, token, offline, thông báo đẩy (FCM), cuộc gọi, gia sư AI.

Tài liệu bao **toàn bộ đồ án**, không chỉ phần backend đã làm xong. Vì vậy mỗi mục có ký hiệu trạng thái:

| Ký hiệu | Nghĩa | Bạn nên |
|---|---|---|
| ✅ | Backend **đã làm và có test**. Chạy được ngay với server dev | Làm thật, gọi API thật, xem chi tiết trong Swagger |
| 🚧 | Đã **thiết kế** trong đặc tả (`PairUp-v2-DacTa-Module.md`) nhưng backend **chưa làm** | Làm giao diện trước với dữ liệu giả (mục 9). Tên API là **dự kiến, có thể đổi**, đừng khóa cứng |
| ⚪ | Tùy chọn / không thuộc app Android | Bỏ qua cho tới khi cả hai bên rảnh |

> Ký hiệu ở đây là **trạng thái làm** (✅ / 🚧 / ⚪). Chúng **khác** ký hiệu mức ưu tiên 🟢 Lõi / 🟡 Nên có / ⚪ Tùy chọn trong đặc tả.

> **Nguồn sự thật cho API ✅ là Swagger của server** (`http://localhost:8080/swagger-ui.html` khi chạy backend; có sẵn ví dụ, mã lỗi,
> yêu cầu đăng nhập cho từng API). Tài liệu này chỉ hướng dẫn cách dùng, không chép lại từng trường. Với mục 🚧, nguồn là đặc tả; khi backend làm xong
> mục nào, mục đó sẽ được đổi sang ✅ và có trong Swagger.

---

## 1. Bản đồ nhanh: cái nào làm được ngay

| Module | Chức năng | Backend | Bạn làm được |
|---|---|---|---|
| 1 | Đăng ký, xác nhận email, đăng nhập, quên mật khẩu, hồ sơ, cài đặt, thiết bị, ảnh đại diện | ✅ | Toàn bộ, với server thật |
| 1b | Mục tiêu hôm nay (ba trạng thái, chuỗi ngày, chi tiết buổi luyện, đổi mục tiêu) | ✅ | Toàn bộ (mục 5.4). Phút luyện thật đến từ ghép cặp và gọi bạn bè; buổi với AI chờ gia sư AI |
| 5a | Tin nhắn riêng (danh sách, lịch sử, gửi/nhận thời gian thực, đã đọc, chặn, gửi ảnh, sửa, thu hồi) | ✅ | Toàn bộ. Cuộc trò chuyện sinh ra khi ghép cặp (mục 6.3) |
| 5b | Kết bạn trong màn chat (gửi lời mời, chấp nhận, từ chối, hủy bạn) | ✅ | Toàn bộ, xem mục 6.7. Không có tìm kiếm người dùng |
| 2 | Ghép cặp luyện nói với người lạ (tìm, bộ lọc, Next, kết thúc), phòng nói chuyện, mic/camera của đối phương, đánh giá 👍/👎, báo cáo | ✅ | Toàn bộ, xem mục 6.10 |
| 3 | Dịch tin nhắn (chat trong phòng chính là tin nhắn riêng, mục 6.10) | — | ✅ Dịch trên máy (ML Kit), không cần backend (mục 7.3) |
| 4 | Gia sư AI (nói với AI, sửa lỗi, gợi ý, tiếp tục buổi cũ, nhận xét, lịch sử, "AI nhớ gì về bạn") | ✅ | Đã nối 18/11/2026, thử trên máy ảo với Gemini thật (mục 7.4). Còn "Kỹ năng trung bình" ở màn Hồ sơ (chưa có API) |
| 5c | Gọi video cho bạn bè từ khung chat, cuộc gọi đến (FCM), cuộc gọi lỡ | ✅ | Toàn bộ, xem mục 6.8 (cần App ID Agora từ bạn backend) |
| 6a | Màn Thông báo (danh sách, chưa đọc, đánh dấu đọc, cuộc gọi lỡ, lời mời kết bạn) | ✅ | Toàn bộ, xem mục 6.9 |
| 6 | Tiến bộ, lịch sử luyện tập, hành trình trình độ, góp ý, báo cáo, nhắc luyện tập | ✅ (đã hiện "kỹ năng so với tuần trước" từ `skills`, mục 6.11) | Toàn bộ, xem mục 6.11; nhắc luyện tập làm trên máy (mục 10.3) |
| 7 | Web admin (React) | ⚪ | Không thuộc app Android |

### 1.1 App Android đã nối đến đâu (09/11/2026)

Bảng trên nói về **backend**. Bảng này nói về **app** trong `android/`:

| Trạng thái | Chức năng |
|---|---|
| **Đã nối, đã thử trên máy ảo** | Tài khoản, hồ sơ, cài đặt, thiết bị, ảnh đại diện; Mục tiêu hôm nay; tin nhắn riêng (chữ), kết bạn, chặn; gọi video bạn bè (Agora, kể cả báo mic/camera); màn Thông báo và thông báo đẩy FCM; Tiến bộ, hành trình trình độ, Lịch sử luyện tập; góp ý kèm ảnh; báo cáo người dùng trong màn gọi; nhắc luyện tập và hẹn lịch luyện (báo thức trên máy) |
| **Đã nối (11/11/2026), chưa thử trên điện thoại** | Gửi ảnh, sửa, thu hồi tin nhắn (mục 6.4b). Đã biên dịch và có test cho quy tắc nút Sửa/Thu hồi; chưa chạy trên máy thật |
| **Đã nối (15/11/2026), đã thử trên máy ảo với người kia là script** | Ghép cặp ngẫu nhiên từ nút "+": tìm, phòng nói chuyện, Next, kết thúc, màn kết thúc (đánh giá, lưu bạn, nhắn tin, báo cáo, chặn), Lịch sử luyện tập có dữ liệu thật (mục 6.10). Chưa thử hai máy thật (hình và tiếng giữa hai người) |
| **Đã nối (15/11/2026), đã thử trên máy thật** | Dịch tin nhắn (mục 7.3): hàng "Dịch" dưới tin chữ không phải tiếng Việt, chạm để dịch sang tiếng Việt rồi mở/ẩn bản dịch; chạy trên máy bằng ML Kit, bộ dịch tải một lần |
| **Đã nối (18/11/2026), đã thử trên máy ảo với Gemini thật** | Gia sư AI (mục 7.4): chủ đề từ server, bắt đầu và tiếp tục buổi, nói từng lượt (lời đáp từng câu, sửa lỗi, gợi ý, ngắt), nhận xét cuối buổi, lịch sử và xem lại buổi, "AI nhớ gì về bạn", khối kỹ năng ở màn Tiến bộ. Chưa thử: nói bằng micro thật (máy ảo dùng lối tắt giữ micro), đọc TTS trên điện thoại thật |
| **Chưa thử thật** | Thông báo đẩy trên điện thoại thật (máy ảo không có tài khoản Google nên Firebase báo mã hết hiệu lực); gọi video giữa hai điện thoại thật |

---

## 2. Thư viện nên dùng

Chọn theo đặc tả (Java, MVVM). Phiên bản: dùng **bản ổn định mới nhất** lúc bạn thêm vào, **trừ** các dòng có số cụ thể bên dưới
(đã chạy thử với server thật trong `ReferenceApiTest`).

| Việc | Thư viện | Dùng ở | Ghi chú |
|---|---|---|---|
| Gọi API REST | `com.squareup.retrofit2:retrofit` **2.11.0**, `converter-gson` **2.11.0** | mọi module | Giao diện mẫu: `PairUpApi.java` ✅ |
| HTTP, WebSocket | `com.squareup.okhttp3:okhttp` **4.12.0** | mọi module | WebSocket cũng dùng OkHttp |
| JSON | Gson (đi kèm converter) | mọi module | Lớp dữ liệu mẫu: `ApiModels.java` ✅ |
| Gỡ lỗi mạng | `okhttp3:logging-interceptor` **4.12.0** | chỉ bản debug | **Không để log header `Authorization`** (xem mục 4.5) |
| STOMP (WebSocket) | **Không dùng thư viện.** Dùng `PairUpStompClient.java` mẫu | 2, 3, 4, 5 | Lý do: `StompProtocolAndroid` bỏ rơi (OkHttp 3.8), `Krossbow` thuần Kotlin. Bản mẫu đã test: tự nối lại, nhịp tim, đăng ký lại kênh |
| Kiến trúc | `androidx.lifecycle` (ViewModel, LiveData) | mọi màn | MVVM theo đặc tả |
| Chuyển màn | Navigation Component | mọi màn | |
| Danh sách | RecyclerView + `ListAdapter` + `DiffUtil` | chat, lịch sử... | Sắp xếp theo `id` chứ không theo thứ tự nhận |
| Lưu cục bộ | **Room** | 5, 6 (offline) | Mục 8. **App hiện chưa dùng** (các màn tải lại từ server) |
| Lưu token | `androidx.security:security-crypto` (`EncryptedSharedPreferences`) | 1 | Theo đặc tả. Nếu IDE báo thư viện này **deprecated**, thay bằng Android Keystore + DataStore/Tink. Cách làm giữ nguyên giao diện `TokenStore` |
| Ảnh | **Glide** | avatar | Dùng Glide thay Coil vì Coil ưu tiên Kotlin |
| Giao diện | Material Components, SwipeRefreshLayout | mọi màn | |
| Thông báo đẩy | Firebase BoM + `firebase-messaging` + plugin `google-services` | 5c, 6 | Đã có dự án Firebase `pairup-d46bb` (mục 10.2) |
| Nhắc luyện tập | `AlarmManager` (báo thức đúng giờ) + `BroadcastReceiver`, có sẵn trong Android | 6 | Đã làm ở `core/reminder/` (mục 10.3). Không dùng WorkManager vì nó không bảo đảm đúng giờ |
| Nhận diện + dịch ngôn ngữ | ML Kit: `com.google.mlkit:language-id`, `com.google.mlkit:translate` | 3 | Chạy **trên máy**, tải mô hình ngôn ngữ một lần (cần mạng lần đầu) |
| Nói thành chữ | `android.speech.SpeechRecognizer` | 4 | Có sẵn trong Android, cần quyền `RECORD_AUDIO` |
| Chữ thành tiếng | `android.speech.tts.TextToSpeech` | 4 | Có sẵn; tốc độ lấy từ `Settings.aiSpeed` ✅ |
| Gọi thoại/video | Agora `io.agora.rtc:full-sdk` **4.6.4** (đã chốt) | 2, 5c | App ID do server trả trong `agora.appId`, app không giữ |
| Kiểm thử | JUnit, Mockito, `okhttp3:mockwebserver` | | Dùng MockWebServer làm "server giả" cho giao diện đang chờ backend |

Quyền trong `AndroidManifest.xml` (thêm dần theo chức năng). Bản dưới là gợi ý ban đầu; danh sách đầy đủ hiện tại xem chính `android/app/src/main/AndroidManifest.xml` (có thêm `MODIFY_AUDIO_SETTINGS`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE_MICROPHONE`, `FOREGROUND_SERVICE_CAMERA`, `RECEIVE_BOOT_COMPLETED`, `USE_EXACT_ALARM`, và `SCHEDULE_EXACT_ALARM` cho Android 12 trở xuống):

```xml
<uses-permission android:name="android.permission.INTERNET"/>
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>   <!-- Android 13+, phải xin lúc chạy -->
<uses-permission android:name="android.permission.RECORD_AUDIO"/>          <!-- gia sư AI, cuộc gọi -->
<uses-permission android:name="android.permission.CAMERA"/>                <!-- gọi video -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>     <!-- giữ cuộc gọi khi ra màn hình chính -->
<uses-permission android:name="android.permission.USE_FULL_SCREEN_INTENT"/> <!-- màn cuộc gọi đến lúc khóa máy -->
```

---

## 3. Dựng dự án và chạy thử với backend

### 3.1 Chạy backend: chỉ cần Docker (không cài Java, Maven, PostgreSQL, Redis)
Cài **Docker Desktop**, mở terminal ở thư mục gốc repo (`git pull` trước), chạy **một lệnh**:

```bash
docker compose -f deploy/docker-compose.yml up -d --build
```
- Lần đầu mất vài phút (dựng ảnh, tải thư viện); các lần sau chỉ vài giây. Sau mỗi lần `git pull` backend có thay đổi, chạy lại đúng lệnh này.
- Mở **`http://localhost:8080/swagger-ui.html`** để thử từng API bằng tay trước khi viết code.
- Chế độ này đã bật sẵn `DEMO_SEED=true` (tài khoản mẫu `an@pairup.test`, `binh@pairup.test`... mật khẩu chung `Demo1234`, đăng nhập được ngay; xem đầu `deploy/docker-compose.yml`), `MAIL_MODE=log`, `MATCH_ALLOW_REMATCH=true` (cho hai tài khoản thử được ghép lại nhiều lần) và `PRACTICE_DEV=true` (API thử cho Mục tiêu hôm nay). Email **không gửi thật**; mã xác nhận 6 số in ra log, lấy bằng:
  ```bash
  docker compose -f deploy/docker-compose.yml logs backend | grep MAIL-LOG
  ```
  (PowerShell: thay `grep MAIL-LOG` bằng `Select-String MAIL-LOG`.) Dòng log có `to=<email>` và mã 6 số trong nội dung.
- Tắt giữ dữ liệu: `docker compose -f deploy/docker-compose.yml stop`. Xóa sạch dữ liệu: `... down -v`.
- Cổng 8080 bị chiếm thì đặt cổng khác: `BACKEND_PORT=8081 docker compose ... up -d` (Windows cmd: `set BACKEND_PORT=8081` trước).
- API ảnh đại diện trả 503 vì chưa có khóa Cloudinary. Muốn thử thì tạo `deploy/.env` như hướng dẫn ở đầu `deploy/docker-compose.yml`.
- Dữ liệu (tài khoản, tin nhắn) nằm trong Docker trên máy bạn, không ảnh hưởng ai khác. Cấu hình này **chỉ để phát triển**.

Người **làm backend** thì dùng `deploy/docker-compose.dev.yml` (chỉ bật PostgreSQL + Redis) và chạy `./mvnw spring-boot:run` để sửa code.

### 3.2 Địa chỉ server
| Bạn chạy app ở đâu | Địa chỉ REST | Địa chỉ WebSocket |
|---|---|---|
| Máy ảo Android Studio | `http://10.0.2.2:8080/` | `ws://10.0.2.2:8080/ws` |
| Điện thoại thật, cùng Wi-Fi với máy chạy backend | `http://<IP-LAN-của-máy>:8080/` | `ws://<IP-LAN>:8080/ws` |
| Chạy thật (sau khi deploy) | `https://api.<tên-miền>/` | `wss://api.<tên-miền>/ws` |

- Địa chỉ gốc Retrofit **bắt buộc kết thúc bằng `/`**.
- Android chặn HTTP không mã hóa mặc định. Bản **debug** cần `android:networkSecurityConfig` cho phép HTTP với `10.0.2.2` / IP LAN. Bản phát hành chỉ dùng HTTPS.
- Đưa địa chỉ vào `BuildConfig` theo từng `buildType`, đừng viết cứng trong code.

### 3.3 Chép code mẫu vào dự án

> **App hiện tại KHÔNG cần mục này.** `android/` đã chép 4 file vào `network/` từ lâu và từ đó **bản trong app đã đi xa hơn bản mẫu** (thêm API cuộc gọi, tiến bộ, lịch sử, góp ý...). Khi thêm API mới, sửa thẳng `network/PairUpApi.java` và `network/ApiModels.java` theo Swagger, **đừng chép đè bằng bản mẫu**.
>
> Bản mẫu còn giữ vì: (1) bộ test của nó kiểm tra hợp đồng API từ phía app; (2) nó có sẵn khai báo Retrofit cũ cho ghép cặp (app thật đã có bản riêng ở `PairUpApi`). Bản mẫu **không có** API gửi ảnh, sửa, thu hồi tin (làm sau khi viết mẫu): lấy từ Swagger. Phần dưới dành cho ai dựng dự án mới.

Thư mục `backend/src/test/java/com/pairup/reference/` có sẵn các file **Java 8, đã test với server thật**. Chép và **đổi tên gói**:

| File | Việc |
|---|---|
| `ApiModels.java` | Lớp dữ liệu (DTO) cho mọi API ✅, đúng với JSON của server |
| `PairUpApi.java` | Giao diện Retrofit cho mọi API ✅ |
| `PairUpAuth.java` | Kho token, tự gắn `Authorization`, **tự làm mới token đúng một lần**, đọc lỗi chuẩn |
| `PairUpStompClient.java` | Máy khách WebSocket/STOMP: tự nối lại, nhịp tim, đăng ký lại kênh, xin lại token |

Test của chúng (`ReferenceApiTest`: 22 ca, `PairUpStompClientTest`: 12 ca) chạy cùng bộ test backend, nên **nếu backend đổi API làm hỏng code mẫu thì test
đỏ và tài liệu này sẽ được sửa**. Khi nào bạn thấy API ✅ trả khác code mẫu, báo bạn backend.

Dựng nhanh:

```java
// Application.onCreate(): một đối tượng dùng chung cho cả app
TokenStore store = new EncryptedTokenStore(context);        // bạn tự cài, bọc EncryptedSharedPreferences, cùng giao diện với InMemoryTokenStore
PairUpAuth.Client client = PairUpAuth.create(
        BuildConfig.API_BASE_URL, store,
        () -> new Handler(Looper.getMainLooper()).post(this::goToLogin));   // hết phiên: về màn Đăng nhập

PairUpApi api = client.api;                  // gọi API
PairUpAuth.SessionManager session = client.session;   // sau đăng nhập: session.onLoggedIn(authResponse)
OkHttpClient http = client.http;             // dùng chung cho WebSocket
```

### 3.4 Cấu trúc thư mục của app và quy tắc thêm file

Dự án nằm ở `android/` (gói `com.example.pairup`). Mã Java chia **theo chức năng**: mỗi chức năng một thư mục chứa đủ màn hình,
ViewModel, adapter và lớp dữ liệu của nó. Tìm một màn hình thì đi theo tên chức năng, không phải lục trong một thư mục phẳng 50 file.

```text
com/example/pairup/
├── PairUpApp.java                 Application: dựng tầng mạng, đặt lại lịch nhắc, xử lý "hết phiên → về màn Đăng nhập"
│
├── core/                          DÙNG CHUNG, không thuộc chức năng nào
│   ├── BaseActivity, Event        Activity cha; bọc sự kiện dùng một lần cho LiveData (toast, điều hướng)
│   ├── PasswordRules, EmailMask   Luật mật khẩu (khớp server: 8-72 ký tự, hoa, thường, số); che email a***@gmail.com
│   ├── DeviceNames                Tên máy gửi lên server khi đăng nhập (hãng + kiểu máy, tối đa 100 ký tự)
│   ├── ImageCompressor            Ảnh đại diện, ảnh góp ý: xoay đúng chiều (EXIF), thu nhỏ, nén JPEG dưới 2 MB
│   ├── RelativeTime, TopicLabels  "2 giờ trước" từ thời điểm ISO; mã chủ đề → tên tiếng Việt
│   ├── SettingsPrefs              Bản sao CÀI ĐẶT trên máy + tên các khóa (nguồn đúng là server, xem data/SettingsSync)
│   ├── NotificationPermission     "Được phép hiện thông báo chưa", đúng cho cả Android 8-12 và 13+ (mục 10.1)
│   ├── reminder/                  ReminderPlan (tính giờ, thuần, có test), ReminderScheduler (đặt báo thức), ReminderReceiver (mục 10.3)
│   └── ui/                        AvatarImages (Glide), LetterAvatarDrawable, ChatAvatar, GoalProgressView, RingProgressView,
│                                  TimePickerBottomSheetFragment
│
├── network/                       TẦNG MẠNG, không biết gì về màn hình
│   ├── ApiClient.java             Điểm truy cập duy nhất: api(), session(), hasSession()
│   ├── PairUpApi.java             Giao diện Retrofit (mọi endpoint app dùng)
│   ├── ApiModels.java             Lớp dữ liệu JSON (request/response) khớp server
│   ├── PairUpAuth.java            Token, tự gắn Authorization, tự làm mới token đúng một lần, đọc lỗi
│   └── PairUpStompClient.java     WebSocket/STOMP: tự nối lại, nhịp tim, đăng ký lại kênh
│
├── data/                          REPOSITORY: nơi duy nhất gọi network, đổi lỗi thành câu tiếng Việt, đẩy kết quả về main thread
│   ├── ResultCallback.java        Nhận kết quả Retrofit (API trả 204 phải bật allowEmptyBody, mục 4.1), dùng chung mọi Repository
│   ├── AuthErrors.java            Mã lỗi của server → câu tiếng Việt (thêm mã mới ở đây, câu ≤ 80 ký tự, có test)
│   ├── AuthRepository.java        Đăng ký, xác nhận email, đăng nhập, quên và đổi mật khẩu, thiết bị đăng nhập, đăng xuất
│   ├── EncryptedTokenStore.java   Lưu token mã hóa (EncryptedSharedPreferences)
│   ├── ProfileRepository.java     Hồ sơ, ảnh đại diện, cài đặt, danh sách người chặn
│   ├── SettingsSync.java          Đồng bộ cài đặt: kéo từ server về máy, đẩy thay đổi lên, đặt lại lịch nhắc
│   ├── ChatRepository.java        Tin nhắn (REST), kết bạn, chặn, báo cáo
│   ├── ChatRealtime.java          Kết nối WebSocket dùng chung cả app (mục 6.2)
│   ├── CallRepository.java        Gọi video bạn bè
│   ├── NotificationRepository.java  Màn Thông báo
│   ├── GoalRepository.java        Mục tiêu hôm nay
│   ├── ProgressRepository.java    Tiến bộ, hành trình trình độ, Lịch sử luyện tập
│   └── FeedbackRepository.java    Góp ý, báo lỗi kèm ảnh chụp màn hình
│
├── splash/        SplashActivity               Màn khởi động; có token → Main, chưa → Đăng nhập
├── auth/                                       ĐĂNG NHẬP / ĐĂNG KÝ / QUÊN MẬT KHẨU
│   ├── login/     LoginActivity, LoginViewModel
│   ├── register/  RegisterActivity (khung + thanh tiến trình), RegisterStep1/2/3Fragment, RegisterVerifyFragment,
│   │              RegisterCompleteActivity, RegisterViewModel (giữ dữ liệu cả 4 bước)
│   └── forgot/    ForgotPasswordActivity + Email/Code/Reset Fragment (3 bước) + ForgotPasswordViewModel + ResetPasswordSuccessDialogFragment
├── main/          MainActivity                 Khung app: thanh điều hướng dưới + NavHost (res/navigation/main_nav_graph.xml);
│                                               xin quyền gọi; mở đoạn chat hoặc màn gọi khi chạm thông báo
├── home/                                       TAB TRANG CHỦ: HomeFragment, TodayGoalFragment, ChangeGoalBottomSheetFragment,
│                                               GoalViewModel, GoalSummary (thuần, có test),
│                                               AiHomeViewModel (chủ đề gợi ý và buổi để tiếp tục, lấy từ server)
├── chat/                                       TAB TIN NHẮN: MessagesFragment (danh sách), ChatFragment (một cuộc trò chuyện),
│                                               ChatSearchFragment, SchedulePracticeFragment (hẹn lịch luyện), các Adapter,
│                                               MessagesViewModel, ChatViewModel, dialog chặn, bottom sheet tùy chọn
├── call/                                       GỌI VIDEO: CallController (giữ cuộc gọi ngoài màn hình), CallSignals (thuần, có test),
│                                               AgoraCall (bọc SDK), CallMediaSync (báo mic/camera, có test), CallForegroundService,
│                                               CallFragment, ReportUserBottomSheetFragment
├── push/          PairUpMessagingService, PushMessage, PushNotifier (ba kênh thông báo), PushTokens   Thông báo đẩy FCM (mục 10.2)
├── notifications/ NotificationsFragment, NotificationsViewModel, NotificationAdapter, bottom sheet tùy chọn
├── progress/      ProgressFragment, ProgressViewModel, ProgressStats (thuần, có test), BarChartView
├── history/       HistoryFragment, HistoryViewModel, HistoryRows (thuần, có test), HistoryAdapter
├── ai/            GIA SƯ AI (mục 7.4): TopicDetailFragment, PracticeFragment + AiPracticeViewModel (buổi luyện), PracticeResultFragment,
│                  ContinuePracticeDialogFragment, FinishPracticeDialogFragment, AndroidSpeechInput (STT), AndroidTtsPlayer (TTS, hàng đợi từng câu),
│                  AiScenarios, AiTurnTracker, UtteranceTracker, ResumeCandidate, PracticeResult (thuần, có test), AiVoiceFragment (cài đặt giọng)
└── profile/                                    TAB HỒ SƠ
    ├── ProfileFragment, EditProfileFragment, ProfileViewModel (hồ sơ dùng chung hai màn), AvatarActions (menu đổi/xóa ảnh)
    ├── settings/  SettingsFragment, ReminderFragment, PrivacyFragment (+ bỏ chặn), ChangePasswordFragment + ViewModel,
    │              LogoutDialog, SyncedSwitch (công tắc gửi lên server ngay)
    ├── devices/   DevicesFragment + DevicesViewModel, DeviceSession (thiết bị đăng nhập)
    └── support/   HelpFragment, FeedbackFragment + FeedbackViewModel + FeedbackForm (thuần, có test), TermsFragment
```

**Ghi chú trạng thái:** chức năng nào đã nối xem bảng ở mục 1.1. Dữ liệu giả còn lại duy nhất là `home/HomeSampleData` (chủ đề gợi ý,
chờ gia sư AI). Khi nối API thì giữ nguyên vị trí file, chỉ thêm Repository/ViewModel theo các quy tắc dưới đây.

#### Quy tắc phụ thuộc (một chiều, không được đảo)

```text
màn hình (Activity/Fragment)  →  ViewModel  →  Repository (data/)  →  network/
```
- Màn hình **không gọi Retrofit/`ApiClient` trực tiếp** (trừ `SplashActivity` chỉ hỏi `hasSession()`); mọi cuộc gọi đi qua Repository.
- `network/` và `data/` **không import** class của màn hình (Activity/Fragment). Cần "làm gì đó với giao diện" (ví dụ về màn Đăng nhập khi
  hết phiên) thì **truyền một `Runnable`/callback từ ngoài vào**, như `PairUpApp` làm với `ApiClient.init(...)`.
- Các thư mục chức năng **không import lẫn nhau** tùy tiện (`chat/` không gọi vào `profile/`). Thứ cần dùng chung thì chuyển vào `core/`.
  Ngoại lệ hiện có: `profile/settings/ChangePasswordFragment` mở `auth/forgot` (link "Quên mật khẩu" và dialog thành công). Chỉ nên thêm ngoại lệ khi điều hướng sang màn của chức năng khác.
- `core/` không import bất kỳ thư mục chức năng nào.

#### Khi thêm chức năng mới, làm theo thứ tự này
1. **Tạo thư mục theo tên chức năng** (chữ thường, một từ): ví dụ `friends/`, `matching/`, `progress/`, `call/`.
   Chức năng con thì lồng một cấp, như `profile/settings/`. Không lồng quá 2 cấp.
2. **Đặt file màn hình vào đó**, tên kết thúc bằng loại của nó: `...Activity`, `...Fragment`, `...Adapter`,
   `...DialogFragment`, `...BottomSheetFragment`, `...ViewModel`. Cần ViewModel thì đặt **cạnh màn hình dùng nó**, không tạo thư mục `viewmodel/` chung.
3. **Dữ liệu từ server**: thêm endpoint vào `network/PairUpApi.java`, lớp JSON vào `network/ApiModels.java`, rồi tạo
   `data/<ChucNang>Repository.java` (ví dụ `data/ProfileRepository.java`, `data/ChatRepository.java`). **Mỗi chức năng một Repository**, đừng nhồi vào `AuthRepository`.
4. **Lớp chỉ phục vụ giao diện của chức năng đó** (ví dụ `ChatConversation`, `DeviceSession`) để trong thư mục chức năng.
   Lớp dùng ở từ 2 chức năng trở lên và **không phụ thuộc chức năng nào** thì chuyển vào `core/` (nếu cần nhiều file cùng loại thì tạo `core/ui/`).
5. **Màn hình mới trong app chính** thì thêm vào `res/navigation/main_nav_graph.xml`. **Activity mới** phải khai báo trong
   `AndroidManifest.xml` bằng đường dẫn theo thư mục, ví dụ `android:name=".auth.login.LoginActivity"`.
6. **Chuỗi chữ** để trong `res/values/strings.xml`, đừng viết cứng trong Java. Màu/kích thước vào `colors.xml` / `dimens.xml`.
7. **Dữ liệu giả tạm** đặt tên có chữ `Sample` hoặc `Fake` (như `HomeSampleData`) và ghi chú rõ để xóa khi nối API thật.

#### Quy tắc đặt tên resource
Android không cho thư mục con trong `res/layout`, nên dùng tiền tố để gom nhóm:

| Loại | Mẫu tên | Ví dụ |
|---|---|---|
| Màn hình Activity | `activity_<chức năng>_<màn>` | `activity_register`, `activity_forgot_password` |
| Fragment | `fragment_<chức năng>_<màn>` | `fragment_register_step1`, `fragment_forgot_code`, `fragment_chat_thread` |
| Dòng trong danh sách | `item_<chức năng>_<mô tả>` | `item_chat_conversation`, `item_device_other` |
| Dialog | `dialog_<mô tả>` | `dialog_logout` |
| Icon | `ic_<mô tả>` | `ic_eye`, `ic_eye_off` |
| Nền / khung vẽ | `bg_<mô tả>` | `bg_step_active`, `bg_code_box_focused` |
| Ảnh | `img_<mô tả>` | `img_profile_avatar` |

Tên file Java và tên layout nên **cùng gốc**: `RegisterStep1Fragment` ↔ `fragment_register_step1`, để nhìn tên là biết cặp.

#### Những điều đừng làm
- Đừng kéo-thả file giữa các thư mục bằng File Explorer. Dùng Android Studio: **chuột phải → Refactor → Move** (IDE tự cập nhật `import`, `AndroidManifest.xml`, `main_nav_graph.xml`).
- Đừng đặt file mới thẳng vào `com/example/pairup/` (chỉ `PairUpApp` ở đó) và đừng tạo thư mục kiểu `utils/`, `helpers/`, `common/` chứa đủ thứ.
- Đừng để một PR vừa **di chuyển file** vừa **đổi logic**: tách riêng để review và để `git` giữ được lịch sử file.
- Đừng ghi token, mật khẩu vào log hoặc `SharedPreferences` thường; chỉ dùng `EncryptedTokenStore` (mục 4.5).

---

## 4. Nền tảng chung (✅, mọi chức năng đều dùng)

### 4.1 Gọi API trên Android
- **Không bao giờ gọi mạng trên luồng chính.** Dùng `call.enqueue(callback)` hoặc chạy trong `ExecutorService` rồi `LiveData.postValue(...)`.
- Retrofit **không ném ngoại lệ khi gặp 4xx/5xx**. Luôn kiểm tra `response.isSuccessful()`, rồi đọc lỗi bằng `PairUpAuth.parseError(response)`.
- `IOException` là **lỗi mạng** (mất sóng, hết giờ): hiện "Không có kết nối", cho thử lại. Đừng đăng xuất vì lỗi này.
- Kết quả `204` (không nội dung) dùng `Call<Void>`. Trong app, `ResultCallback` của API đó phải tạo với `allowEmptyBody = true`, nếu không mọi lần thành công bị coi là lỗi (lỗi này từng xảy ra với báo mic/camera).

Khuôn mẫu một lần gọi (đặt trong Repository, ViewModel quan sát LiveData):

```java
public void login(String email, String password) {
    state.setValue(Resource.loading());
    api.login(new LoginRequest(email, password, Build.MODEL)).enqueue(new Callback<AuthResponse>() {
        @Override public void onResponse(Call<AuthResponse> c, Response<AuthResponse> r) {
            if (r.isSuccessful()) {
                session.onLoggedIn(r.body());                 // lưu CẢ HAI token
                state.postValue(Resource.success(r.body().user));
            } else {
                ApiError e = PairUpAuth.parseError(r);        // e.code, e.message, e.details
                state.postValue(Resource.error(e));           // màn hình dựa vào e.code, KHÔNG dựa vào chữ trong e.message
            }
        }
        @Override public void onFailure(Call<AuthResponse> c, Throwable t) {
            state.postValue(Resource.networkError());         // mất mạng
        }
    });
}
```

### 4.2 Token
- **Access token** sống **15 phút**, gửi trong header `Authorization: Bearer ...` (`AuthInterceptor` tự gắn).
- **Refresh token** sống **30 ngày**, **chỉ dùng được một lần**: mỗi lần làm mới, server trả **cả hai token mới**. Phải lưu cả hai.
- `TokenAuthenticator` lo việc làm mới khi gặp `401`. Nhiều yêu cầu cùng hết hạn thì **chỉ làm mới một lần**; nếu làm mới trùng, server coi là refresh token bị đánh cắp và **đăng xuất cả thiết bị**. Vì thế không tự viết thêm chỗ nào gọi `/api/auth/refresh`.
- Làm mới bị từ chối (`INVALID_REFRESH`, `REFRESH_REUSED`, `ACCOUNT_BANNED`): xóa token, gọi `onSessionExpired` → về màn Đăng nhập.
- Làm mới gặp lỗi tạm thời (mạng, 5xx, 429): **giữ phiên**, yêu cầu báo lỗi mạng.
- Đổi mật khẩu trả **token mới** và token cũ chết ngay: gọi `session.onLoggedIn(response)` để lưu.
- Đăng xuất: gọi `api.logout()` rồi `session.onLoggedOut()` (xóa token), dừng WebSocket, xóa dữ liệu cục bộ của người dùng.

### 4.3 Lỗi chuẩn
Mọi lỗi có dạng `{"code": "...", "message": "...", "details": {...}}`. `details` chỉ có khi `VALIDATION_ERROR` (tên trường → lý do, hiện cạnh ô nhập).

| HTTP | `code` | Khi nào | App làm gì |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | Dữ liệu sai | Hiện `details[trường]` cạnh ô nhập. Không có `details` mà `message` khác câu chung "Dữ liệu không hợp lệ" thì đó là lỗi nghiệp vụ: hiện `message` (ví dụ "Mật khẩu mới phải khác mật khẩu cũ"); `data/AuthErrors` đã làm vậy |
| 400 | `INVALID_CODE` | Mã email sai/hết hạn | "Mã không đúng hoặc đã hết hạn", cho xin mã mới |
| 400 | `INVALID_CURRENT_PASSWORD` | Đổi mật khẩu, nhập sai mật khẩu hiện tại | Báo ở ô mật khẩu hiện tại |
| 400 | `INVALID_IMAGE` | Tệp ảnh đại diện không đọc được | Báo chọn ảnh khác |
| 401 | `INVALID_CREDENTIALS` | Sai email hoặc mật khẩu | Báo chung, không nói sai cái nào |
| 401 | `INVALID_REFRESH`, `REFRESH_REUSED` | Phiên hết | Về màn Đăng nhập (đã tự xử lý) |
| 401 | `UNAUTHORIZED` | Chưa đăng nhập / token hỏng | Đã tự xử lý bằng làm mới token |
| 403 | `EMAIL_NOT_VERIFIED` | Đăng nhập khi chưa xác nhận email | Chuyển sang màn nhập mã email (mục 5.1) |
| 403 | `ACCOUNT_BANNED` | Tài khoản bị khóa | Báo, không cho thử lại |
| 403 | `BLOCKED` | Nhắn tin khi một bên đã chặn | Hiện "Đã chặn", tắt ô nhập |
| 403 | `FEATURE_DISABLED` | Tính năng tạm tắt (ví dụ API thử `api/dev/practice` khi server tắt `PRACTICE_DEV`) | Ẩn chức năng |
| 404 | `NOT_FOUND` | Không có cuộc trò chuyện/người dùng/thiết bị, hoặc **không thuộc về mình** | Làm mới danh sách |
| 409 | `EMAIL_TAKEN` | Email đã đăng ký | Gợi ý đăng nhập |
| 409 | `CLIENT_MSG_ID_REUSED` | Dùng lại mã tin ở cuộc trò chuyện khác | Lỗi lập trình, sinh mã mới |
| 413 | `PAYLOAD_TOO_LARGE` | Ảnh tải lên quá 2 MB | Nén ảnh nhỏ hơn rồi gửi lại |
| 429 | `TOO_MANY_REQUESTS` | Gửi quá dày (mục 4.4) | "Thử lại sau ít phút", khóa nút một lúc |
| 502 | `AVATAR_UPLOAD_FAILED`, `AVATAR_DELETE_FAILED` | Dịch vụ ảnh lỗi | Cho thử lại |
| 503 | `STORAGE_UNAVAILABLE` | Chưa bật lưu ảnh ở server | Ẩn nút đổi ảnh |
| 5xx | `INTERNAL_ERROR` | Lỗi server | "Có lỗi xảy ra, thử lại" |

Nếu gặp mã lạ, hiện `message` làm phương án dự phòng; **quyết định hành vi theo `code`**, không theo chữ.

### 4.4 Giới hạn tốc độ (để biết vì sao bị 429 và đừng gửi dồn)
| Việc | Giới hạn |
|---|---|
| Đăng ký | 5 lần / giờ / mạng |
| Đăng nhập | 10 lần / 15 phút / email, 30 lần / 15 phút / mạng |
| Làm mới token | 60 lần / phút / mạng |
| Đổi mật khẩu | 5 lần / 15 phút / người dùng |
| Xin mã email | 3 lần / giờ / email, 10 lần / giờ / mạng. Có `resendAfterSeconds` (60 s) để khóa nút "Gửi lại" |
| Nhập mã email / đặt lại mật khẩu | 30 lần / 15 phút / mạng |
| Tải ảnh đại diện | 10 lần / giờ / người dùng |
| Gửi tin nhắn | 20 tin / 10 giây / người dùng |

### 4.5 Bảo mật phía app
- Token chỉ để trong `EncryptedSharedPreferences` (hoặc Keystore), **không ghi log, không đưa vào URL, không lưu SharedPreferences thường**.
- Bản debug dùng `HttpLoggingInterceptor` thì dùng mức `BASIC`, hoặc `redactHeader("Authorization")`.
- Tắt sao lưu tự động của token (`android:allowBackup="false"` hoặc loại trừ file lưu token).
- Khóa mô hình: đừng tin dữ liệu "ai là người gửi" từ nội dung; luôn dùng `senderId` do server trả.

### 4.6 Quy ước dữ liệu
- Thời gian: chuỗi ISO-8601 **giờ UTC** (`2026-10-26T08:30:00Z`). Đổi sang giờ máy khi hiển thị (`java.time` dùng được từ minSdk 26, thấp hơn thì bật desugaring).
- `id` là số nguyên (`long`). Người dùng, cuộc trò chuyện, tin nhắn đều có `id` tăng dần → **dùng `id` để sắp xếp và loại trùng**.
- Cập nhật từng phần (`PUT` hồ sơ, cài đặt): chỉ gửi trường nào đổi; trường để `null` thì Gson không gửi, server giữ nguyên.

---

## 5. Module 1: Tài khoản, hồ sơ, cài đặt ✅

### 5.1 Màn hình → API

| Màn hình (Figma) | API | Ghi chú |
|---|---|---|
| Splash | (đọc `TokenStore`) | Có refresh token → vào Trang chủ, gọi `GET /api/users/me`; không có → màn Đăng nhập. Đừng chờ mạng ở Splash quá lâu |
| Đăng nhập ✅ | `POST /api/auth/login` | Gửi `deviceName` = `DeviceNames.current()`. Chỉ đăng nhập bằng **email** (server không có đăng nhập bằng số điện thoại). Lỗi `EMAIL_NOT_VERIFIED`: app báo "hãy đăng ký lại bằng email này để nhận mã mới" (đăng ký lại với email chưa xác nhận sẽ ghi đè dữ liệu chờ và gửi mã mới), chưa có đường tắt thẳng sang màn nhập mã |
| Tạo tài khoản bước 1–4 (email, mật khẩu, tên/trình độ, mục tiêu/số phút) | gom đủ rồi gọi **một lần** `POST /api/auth/register` | Server trả `201`, **chưa có token**. Lưu dữ liệu 4 bước ở ViewModel, chỉ gọi API ở bước cuối |
| Kiểm tra email (nhập mã 6 số) | `POST /api/auth/verify-email`, `POST /api/auth/resend-verification` | Thành công trả **token** (đã đăng nhập luôn). Khóa nút Gửi lại `resendAfterSeconds` giây. Mã hết hạn sau `codeExpiresInSeconds` (10 phút) |
| Quên mật khẩu → Kiểm tra email → Đặt mật khẩu mới ✅ | `POST /api/auth/forgot-password` → `verify-reset-code` → `reset-password` | `forgot-password` luôn trả `204` dù email có tồn tại hay không (không lộ thông tin). `resetToken` chỉ dùng được một lần, sống `expiresInSeconds` (10 phút); hết hạn thì app báo và đưa về bước nhập email. Gửi lại mã cách nhau tối thiểu **60 giây**, tối đa 3 mã mỗi giờ. Đặt lại xong thì **mọi thiết bị bị đăng xuất**, app xóa token và về màn Đăng nhập. Mật khẩu mới trùng mật khẩu cũ: `400 VALIDATION_ERROR` "Mật khẩu mới phải khác mật khẩu cũ", `resetToken` **vẫn còn** nên cho gõ lại ngay |
| Hồ sơ cá nhân / Chỉnh sửa hồ sơ ✅ | `GET`, `PUT /api/users/me` | `PUT` từng phần. Mục tiêu: `DAILY`, `TRAVEL`, `WORK`, `EXAM`, `FUN`. Số phút mỗi ngày: 5, 10, 15, 30. Trình độ: `A1`, `B1`, `C1` |
| Ảnh đại diện ✅ | `POST /api/users/me/avatar` (multipart, phần tên **`file`**), `DELETE ...` | Xem 5.2. App chọn ảnh bằng bộ chọn ảnh của hệ thống (không cần xin quyền), nén bằng `ImageCompressor` (xoay đúng chiều, dưới 2 MB), hiện bằng Glide; chưa có ảnh thì hiện chữ cái đầu của tên |
| Thiết bị đăng nhập ✅ | `GET /api/users/me/sessions`, `DELETE /api/users/me/sessions/{familyId}`, `POST /api/auth/logout-all?keepCurrent=true` | `current = true` là máy này (không cho tự xóa ở danh sách, dùng Đăng xuất). Xóa máy khác thì máy đó bị đá ngay, cả WebSocket. Server chỉ lưu **tên máy** và **lần hoạt động cuối** (không có hệ điều hành hay vị trí), nên thẻ thiết bị khác chỉ hiện hai thông tin đó. Nút "Đăng xuất khỏi tất cả các thiết bị" của app là **tất cả máy KHÁC**: gọi `POST /api/auth/logout-all?keepCurrent=true` (một yêu cầu, máy đang cầm giữ nguyên token). Không truyền `keepCurrent` thì `logout-all` đăng xuất cả máy này |
| Đổi mật khẩu ✅ | `PUT /api/users/me/password` | Trả token mới (4.2), app lưu ngay để máy này vẫn đăng nhập. Các máy khác bị đăng xuất. Sai mật khẩu hiện tại: `INVALID_CURRENT_PASSWORD`. Mật khẩu mới trùng mật khẩu hiện tại: `400 VALIDATION_ERROR` "Mật khẩu mới phải khác mật khẩu cũ" |
| Cài đặt (Nhắc luyện tập, Giọng gia sư AI, Quyền riêng tư, thông báo) ✅ | `GET`, `PUT /api/users/me/settings` | Từng phần. Bảng trường ở 5.3. App kéo cài đặt về khi mở app và khi mở màn Cài đặt; đổi thì gửi lên, lỗi thì công tắc tự gạt lại. Nhắc luyện tập đặt báo thức trên máy theo `reminder*` (mục 10.3); công tắc "Bật thông báo khi không mở app" ở màn Thông báo là `pushEnabled` |
| Người đã chặn (trong Quyền riêng tư) ✅ | `GET /api/conversations` (lọc `blockStatus = BLOCKED_BY_ME`), `POST /api/conversations/{id}/unblock` | Server không có API danh sách chặn riêng |
| Đăng xuất ✅ | `POST /api/auth/logout` | App **luôn xóa token trên máy** dù gọi API lỗi (mất mạng, token hết hạn), vì người dùng đã chọn đăng xuất |

**Luồng đăng ký trọn vẹn:** `register` (201) → màn nhập mã → `verify-email` (nhận token, đăng nhập luôn) → Trang chủ. Nếu người dùng thoát giữa chừng,
lần sau đăng nhập sẽ gặp `EMAIL_NOT_VERIFIED`: đưa họ thẳng vào màn nhập mã, và gọi `resend-verification` nếu cần. Tài khoản chưa xác nhận bị **xóa sau 24 giờ**.

### 5.2 Ảnh đại diện
Server tự cắt vuông 512 px và mã hóa lại JPEG, nên app **không cần cắt chính xác**, nhưng nên nén trước để đỡ tốn mạng.
**Gửi ảnh nén từ `Bitmap` (đã xoay đúng chiều), đừng gửi file gốc từ máy ảnh**: server không đọc cờ xoay EXIF nên ảnh chụp dọc có thể bị nằm ngang.

```java
Bitmap bmp = /* giải mã ảnh người dùng chọn, thu nhỏ cạnh dài còn ≤ 1600 px */;
ByteArrayOutputStream out = new ByteArrayOutputStream();
bmp.compress(Bitmap.CompressFormat.JPEG, 85, out);
RequestBody body = RequestBody.create(out.toByteArray(), MediaType.parse("image/jpeg"));
MultipartBody.Part part = MultipartBody.Part.createFormData("file", "avatar.jpg", body);   // tên phần PHẢI là "file"
api.uploadAvatar(part).enqueue(...);                                                       // trả User có avatarUrl mới
```
- **Ảnh tối đa 2 MB** (quá thì `413 PAYLOAD_TOO_LARGE`): bước nén trên đảm bảo điều đó; nếu `out.size() > 2 MB` thì hạ chất lượng/kích thước rồi nén lại.
- `avatarUrl` là địa chỉ HTTPS tải thẳng từ Cloudinary và **đổi sau mỗi lần tải lên**, nên Glide không bị dính ảnh cũ trong cache; chỉ cần nạp lại địa chỉ mới từ hồ sơ mà server trả về.
- `avatarUrl = null` → hiện chữ cái đầu của tên.

### 5.3 Trường cài đặt (`Settings`)
| Trường | Kiểu | Màn hình | Ghi chú |
|---|---|---|---|
| `reminderEnabled`, `reminderTime`, `reminderDays` | bool, `"HH:mm:ss"` (gửi `"HH:mm"`), số nguyên | Nhắc luyện tập | `reminderDays` là **mặt nạ bit**: bit0 = Thứ 2 … bit6 = Chủ nhật; 127 = mọi ngày. Dùng để đặt báo thức nhắc luyện tập (mục 10.3) |
| `aiSpeed` | số thực | Giọng gia sư AI | Chỉ nhận **0.75, 1.0, 1.25**; truyền vào `TextToSpeech.setSpeechRate` |
| `aiShowSubtitle`, `aiShowTranslation` | bool | Giọng gia sư AI | |
| `aiMemoryEnabled` | bool | Quyền riêng tư | AI nhớ các buổi trước |
| `showOnline`, `allowInvites` | bool | Quyền riêng tư | |
| `pushEnabled` | bool | Thông báo | |

Cài đặt đổi ở máy này thì lưu lên server; các máy khác đọc lại khi mở màn Cài đặt (không cần đẩy thời gian thực).

### 5.4 Mục tiêu hôm nay ✅

Thẻ "Mục tiêu hôm nay" ở **Trang chủ** và màn **Mục tiêu hôm nay** (ba trạng thái: Đang đạt, Chưa đạt, Đã đạt, cùng cửa sổ "Đổi") dùng **một API đọc** và API sửa hồ sơ có sẵn.

| Việc | API | Ghi chú |
|---|---|---|
| Thẻ ở Trang chủ, màn Mục tiêu hôm nay | `GET /api/goals/today` | Gọi khi mở màn và **mỗi lần quay lại màn** (`onResume`), vì buổi luyện chỉ được tính khi đã **kết thúc** |
| Nút "Đổi" → chọn 5 / 10 / 15 / 30 phút → Lưu | `PUT /api/users/me` `{"dailyGoalMinutes": 15}` | Chỉ nhận 5, 10, 15, 30. Mục tiêu mới **áp dụng từ ngày mai** (xem dưới) |
| Dòng "Giao tiếp, Công việc" dưới thanh tiến độ ở Trang chủ | `GET /api/users/me` → `goals` | Đổi mã (`DAILY`, `TRAVEL`, `WORK`, `EXAM`, `FUN`) sang tên tiếng Việt ở app |

`GET /api/goals/today` trả:

```json
{
  "date": "2026-10-29",
  "state": "IN_PROGRESS",
  "goalMinutes": 10,
  "doneSeconds": 420,
  "streak": { "current": 12, "best": 15, "atRisk": true },
  "sessions": [
    { "id": 32, "kind": "HUMAN", "topic": null,
      "peer": { "id": 7, "displayName": "Linh", "avatarUrl": null }, "durationSeconds": 180, "startedAt": "2026-10-29T10:40:00Z" },
    { "id": 31, "kind": "AI", "topic": "Gọi món ở nhà hàng", "peer": null, "durationSeconds": 240, "startedAt": "2026-10-29T10:35:00Z" }
  ]
}
```

**Chọn màn hình theo `state`:**

| `state` | Màn hình | Hiển thị |
|---|---|---|
| `NOT_STARTED` | Mục tiêu hôm nay: **Chưa đạt** | `0/10 phút`. Nếu `streak.atRisk` thì hiện khung cảnh báo "Chuỗi **N** ngày sẽ mất nếu bạn không luyện trước 24:00 hôm nay" (N = `streak.current`). Mục "Bắt đầu nhanh": hai nút điều hướng sang màn luyện với AI / luyện với người (backend chưa có gợi ý kịch bản nên dùng nút tĩnh; số bạn đang online lấy từ `onlineFriends`, mục 6.12) |
| `IN_PROGRESS` | Mục tiêu hôm nay: **Đang đạt** | Vòng tròn `7/10 phút`. Dòng "Còn **3 phút** để giữ chuỗi **12 ngày**" (chỉ hiện khi `streak.current > 0`). Mục "Hôm nay bạn đã luyện" = `sessions` |
| `ACHIEVED` | Mục tiêu hôm nay: **Đã đạt** | "Đạt mục tiêu hôm nay! Bạn đã luyện nói **10 phút**", thẻ "**12** ngày liên tiếp / Kỷ lục của bạn: **15** ngày" (`streak.current`, `streak.best`) |

**Công thức hiển thị (làm ở app, đừng làm ở server):**
- Số phút đã luyện = `doneSeconds / 60` (chia nguyên, làm tròn xuống). Thanh/vòng tiến độ = `doneSeconds / (goalMinutes * 60)`, tối đa 100%.
- "Còn N phút" = `ceil((goalMinutes * 60 - doneSeconds) / 60.0)`. Chỉ hiện khi `IN_PROGRESS`.
- Thời lượng một buổi: dưới 60 giây hiện `45"`, từ 60 giây hiện `4'` (chia nguyên).
- Dòng trong "Hôm nay bạn đã luyện": `kind = AI` → biểu tượng robot, tiêu đề "Với gia sư AI", phụ đề `topic`; `kind = HUMAN` → biểu tượng người, "Với người", phụ đề `peer.displayName`, ảnh `peer.avatarUrl` (có thể `null`, và `peer` cũng `null` nếu người kia đã xóa tài khoản). Thứ tự đã là mới nhất trước.
- Giờ hiển thị cạnh buổi luyện: đổi `startedAt` (UTC) sang giờ máy.

**Quy tắc cần biết:**
- Ngày tính theo **giờ Việt Nam**, hết ngày lúc **24:00 giờ Việt Nam**, không phụ thuộc giờ điện thoại.
- Buổi luyện **dưới 30 giây không được tính**. Buổi đang diễn ra chưa được tính, chỉ tính khi **kết thúc**: sau khi kết thúc phải gọi lại API.
- Mục tiêu của **hôm nay** không đổi trong ngày. Người dùng bấm "Đổi" thì hồ sơ đổi ngay (`GET /api/users/me` thấy số mới) nhưng `goalMinutes` của hôm nay **giữ nguyên số cũ**, từ ngày mai mới dùng số mới. Vì vậy sau khi `PUT` thành công chỉ hiện thông báo "Mục tiêu mới được áp dụng vào ngày mai" và **đừng tự đổi con số `goalMinutes` đang hiển thị**.
- Chuỗi: tăng 1 mỗi ngày đạt mục tiêu; bỏ một ngày là về 0 (kỷ lục `best` giữ nguyên). `streak.current` đã **tính cả hôm nay** nếu hôm nay đã đạt.

**Dữ liệu thật:** phút luyện được ghi khi một buổi ghép cặp hoặc cuộc gọi bạn bè kết thúc (buổi với gia sư AI chờ Module 4). Muốn dựng nhanh các trạng thái mà không phải gọi thật, dùng **API thử** (bật sẵn nếu bạn chạy bằng Docker; chạy tay thì đặt `PRACTICE_DEV=true` trong `backend/.env`). Khi các chức năng thật hoàn thành, API thử sẽ bị bỏ.

| Muốn thấy | Làm gì (Swagger, nhóm "9. Mục tiêu hôm nay", hai API đánh dấu tạm) |
|---|---|
| Chưa đạt (0/10) | `DELETE /api/dev/practice` (xóa sạch), hoặc tài khoản mới |
| Đang đạt (7/10) | `POST /api/dev/practice` `{"kind":"AI","topic":"Gọi món ở nhà hàng","seconds":240}`, rồi `{"kind":"HUMAN","peerId":<id người khác>,"seconds":180}` |
| Đã đạt | gọi thêm cho tổng từ 600 giây trở lên (mục tiêu mặc định 10 phút) |
| Chuỗi 3 ngày | mỗi lần đủ 600 giây, với `"daysAgo": 2`, rồi `1`, rồi `0` (gọi từ ngày cũ đến ngày mới) |
| Chuỗi sắp mất (`atRisk`) | đủ 600 giây với `"daysAgo": 1` và hôm nay chưa luyện |

Mỗi lần gọi `POST` trả `counted` (false nếu dưới 30 giây) và `today` (đúng nội dung `GET /api/goals/today`), nên không cần gọi lại API đọc.

---

## 6. Tin nhắn riêng (Module 5a) ✅

Đây là chức năng thời gian thực đầu tiên. Thiết kế và giao thức chi tiết (từng khung STOMP, mã lỗi, ví dụ) ở **`docs/websocket.md`**, mục 9. Dưới đây là cách ghép vào app.

### 6.1 Màn hình → API

| Màn hình | Dữ liệu | Nguồn |
|---|---|---|
| Chat (danh sách cuộc trò chuyện) | người kia, tin cuối, số chưa đọc, trạng thái bạn bè/chặn | `GET /api/conversations` (sắp mới nhất trước) |
| Tìm chat | lọc **trên máy** theo tên người kia | danh sách đã tải |
| Tin nhắn (màn chat) | lịch sử | `GET /api/conversations/{id}/messages` (mới nhất; `before=` cuộn lên; `after=` lấy bù) |
| Gửi tin | | WebSocket `SEND /app/dm/send` |
| Nhận tin, xác nhận, đã đọc | | WebSocket `SUBSCRIBE /user/queue/dm` (`MESSAGE`, `ACK`, `READ`, `MESSAGE_EDITED`, `MESSAGE_DELETED`) |
| Gửi ảnh | | `POST /api/conversations/{id}/images?clientMsgId=...` (multipart, phần `file`), xem mục 6.4b |
| Sửa tin chữ của mình | | `PUT /api/conversations/{id}/messages/{messageId}` `{content}`, xem mục 6.4b |
| Thu hồi tin của mình | | `DELETE /api/conversations/{id}/messages/{messageId}`, xem mục 6.4b |
| Báo đã đọc | | `POST /api/conversations/{id}/read` `{upToMessageId}` |
| Chặn / Bỏ chặn (tin nhắn khi chạm vào, menu `⋮`) | | `POST /api/conversations/{id}/block`, `.../unblock` |
| Nút gọi góc phải | | Chỉ bật khi `friendStatus == "FRIENDS"` (gọi video, mục 6.8) |

### 6.2 Vòng đời kết nối WebSocket
Tạo **một** `PairUpStompClient` dùng chung cả app (ví dụ trong một lớp `RealtimeManager`), không tạo mỗi màn một cái (server giới hạn 5 kết nối mỗi người).

> **Đã làm sẵn trong app:** `data/ChatRealtime.java` (nối khi có màn đang hiện và đã đăng nhập, ngắt khi ra nền hoặc đăng xuất, mỗi lần nối tạo client mới, phát sự kiện về main thread), `data/ChatRepository.java` (REST), `chat/MessagesViewModel` (danh sách) và `chat/ChatViewModel` (một đoạn chat: gửi với `clientMsgId`, đang gửi / gửi lỗi / đã xem, đang nhập, lấy bù, tải tin cũ, chặn). Màn Tin nhắn, Tìm chat và Đoạn chat đã dùng dữ liệu thật; dữ liệu mẫu `ChatSampleData` đã bỏ. Đã có thêm: nút kết bạn, hẹn lịch luyện (báo thức trên máy). Gửi ảnh, sửa, thu hồi tin (mục 6.4b) đã nối ngày 11/11/2026. Dịch bằng ML Kit đã làm ngày 15/11/2026 (mục 7.3). Trạng thái online của bạn bè đã nối ngày 15/11/2026 (mục 6.12). Chưa làm: xem ảnh chat phóng to toàn màn hình.

```java
PairUpStompClient ws = new PairUpStompClient(BuildConfig.WS_URL, client.http, client.session, new PairUpStompClient.Listener() {
    @Override public void onConnected() {
        // Đã nối và các kênh đã được đăng ký lại. VIỆC LẤY BÙ (6.5) làm ở đây.
        refreshConversations();
        catchUpOpenConversation();
    }
    @Override public void onMessage(String destination, String body) {
        // Chạy trên luồng "pairup-stomp", KHÔNG phải luồng chính: ghi Room / postValue, đừng đụng View
        if ("/user/queue/dm".equals(destination)) handleDm(gson.fromJson(body, DmEvent.class));
        else if ("/user/queue/errors".equals(destination)) handleSendError(gson.fromJson(body, ApiError.class));
    }
    @Override public void onAuthLost() { /* hết cách xin token */ goToLoginOnMainThread(); }
});
ws.subscribe("dm", "/user/queue/dm");          // gọi trước start() cũng được; sẽ tự đăng ký lại sau mỗi lần nối
ws.subscribe("err", "/user/queue/errors");
```

Khi nào nối/ngắt:
| Sự kiện | Việc |
|---|---|
| Đăng nhập thành công, hoặc mở app khi đã có token | `ws.start()` |
| App ra nền (dùng `ProcessLifecycleOwner`, `ON_STOP`) | `ws.stop()`. Hệ điều hành sẽ làm chết socket nền; tin lúc đó đến bằng thông báo đẩy FCM `MESSAGE` (mục 10.2) và lấy bù khi mở lại |
| App trở lại (`ON_START`) | tạo `PairUpStompClient` **MỚI** rồi `start()`; `onConnected` sẽ lấy bù. **`stop()` tắt hẳn đối tượng (không dùng lại được)**: gọi `start()` lại trên đối tượng đã `stop()` sẽ không nối nữa và im lặng |
| Đăng xuất / `onSessionExpired` | `ws.stop()` |

Server tự đóng kết nối trong các trường hợp sau; `PairUpStompClient` đã xử lý, bạn chỉ cần biết:
| Mã đóng | Nghĩa | Hành vi mẫu |
|---|---|---|
| `4401` REVOKED | Token bị thu hồi (đăng xuất mọi máy, đổi mật khẩu, bị khóa) | Xin token mới; không được thì `onAuthLost` |
| `4408` MAX_AGE | Kết nối đã 24 giờ | Tự nối lại bằng token mới, người dùng không thấy gì |
| `4400` NO_CONNECT | Không gửi `CONNECT` trong 5 giây | Lỗi lập trình |
| `1009` | Khung quá 64 KB | Lỗi lập trình |
| `1006` | Mất mạng | Nối lại theo backoff 1→30 giây (có nhiễu ngẫu nhiên) |
| Khung `ERROR` `FORBIDDEN_DESTINATION` | Đăng ký kênh không được phép | Dừng, lỗi lập trình |
| Khung `ERROR` `TOO_MANY_CONNECTIONS` | Quá 5 kết nối | Dừng, đóng bớt |

Nhịp tim 10 giây do thư viện mẫu gửi và canh; mạng chập chờn thì tự phát hiện và nối lại, không cần làm gì thêm.

### 6.3 Có cuộc trò chuyện để thử (chỉ qua ghép cặp)
Cuộc trò chuyện với người lạ sinh ra **ngay khi hai người được ghép cặp** (Module 2, mục 6.10; mã nằm trong `session.conversationId`). Kết bạn không tạo cuộc trò chuyện, chỉ làm việc trên cuộc trò chuyện đã có. **Đường tạo cuộc trò chuyện trực tiếp (`POST /api/conversations`) đã bỏ**, nên không còn cách tạo cuộc trò chuyện thử bằng tay. Muốn có cuộc trò chuyện để thử chat:
1. Đăng ký 2 tài khoản (hai máy ảo, hoặc máy ảo + Swagger).
2. Cả hai nối WebSocket, rồi lần lượt gọi `POST /api/match/join` (hai người cùng bậc trình độ sẽ được ghép; mặc định cùng bậc A, B hoặc C).
3. Lấy `session.conversationId` từ kết quả: đó là cuộc trò chuyện để nhắn thử.

**Chưa có tài khoản Agora?** Ghép cặp vẫn cần server "bật gọi video", nếu không `join` trả `503 CALL_NOT_CONFIGURED`. Để thử **chỉ phần chat**, đặt trong `deploy/.env` dòng `AGORA_APP_ID=bat-ky-chuoi-nao` (không đặt `AGORA_APP_CERTIFICATE`): ghép cặp và chat chạy bình thường, riêng phần vào phòng gọi sẽ không vào được (token rỗng). Server dev bật sẵn `MATCH_ALLOW_REMATCH=true` nên hai tài khoản thử ghép lại được nhiều lần.

### 6.4 Gửi và nhận tin (tóm tắt, chi tiết ở `docs/websocket.md` mục 9)
1. Người dùng bấm Gửi: tạo `clientMsgId = UUID.randomUUID().toString()`, **ghi ngay vào Room** với trạng thái `SENDING`, hiện lên màn hình.
2. Gửi `ws.send("/app/dm/send", gson.toJson(new DmSendRequest(convId, clientMsgId, text)))`. Nếu `send` trả `false` (chưa nối), giữ `SENDING`, sẽ gửi lại lúc `onConnected`.
3. Nhận `ACK` có `message.clientMsgId` trùng → gán `id`, `createdAt` chính thức, đổi sang `SENT`. (Máy khác của chính bạn cũng nhận `ACK`; nếu không có tin nào chờ khớp thì thêm như tin mới.)
4. Nhận `MESSAGE` → thêm vào Room. Cuộc trò chuyện chưa có trong danh sách → `GET /api/conversations`.
5. Nhận lỗi ở `/user/queue/errors` có `details.clientMsgId` → đánh dấu tin đó `FAILED`, hiện nút "Gửi lại" (gửi lại với **đúng `clientMsgId` cũ**).
6. Nhận `READ` → mọi tin của mình có `id ≤ upToMessageId` hiện "đã xem".
7. Đang gõ: gửi `ws.send("/app/dm/typing", "{\"conversationId\":12}")` **mỗi khoảng 3 giây nếu còn gõ** (không gửi mỗi phím). Nhận `TYPING` (`conversationId`, `typingUserId`) → hiện "đang nhập..." và tự tắt sau khoảng 5 giây, hoặc ngay khi nhận `MESSAGE` của người đó. Không lưu, không có lỗi khi bị chặn hay gửi quá nhanh (server bỏ qua).

**Luôn sắp tin theo `id`, loại trùng theo `id` và `clientMsgId`.** Tin có thể đến sai thứ tự hoặc đến hai lần (ACK + lấy bù).

### 6.4b Gửi ảnh, sửa tin, thu hồi tin ✅ (backend xong; app đã nối 11/11/2026, chưa thử trên điện thoại)

**Cách app đã nối (để người đọc code tìm đúng chỗ):**

| Việc | Ở đâu trong app |
|---|---|
| Khai báo API (3 hàm) và model (`Message` có `type`, `imageUrl`, `editedAt`, `deleted`) | `network/PairUpApi.java`, `network/ApiModels.java`; gọi qua `data/ChatRepository` (`sendImage`, `editMessage`, `deleteMessage`) |
| Gửi ảnh | Nút ảnh cạnh ô nhập (`btn_chat_attach`) mở bộ chọn ảnh của hệ thống (không cần xin quyền). `ChatViewModel.sendImage`: hiện ngay ảnh vừa chọn ở trạng thái "đang gửi", nén bằng `ImageCompressor` ở luồng nền, tải lên bằng REST với `clientMsgId`; lỗi thì "gửi lỗi, chạm để gửi lại" (gửi lại đúng `clientMsgId` cũ) |
| Sửa, thu hồi | Giữ lâu tin của mình: `MessageActionsBottomSheetFragment` (hàng Sửa chỉ hiện với tin chữ còn trong 15 phút, luật ở `MessageRules`) rồi `EditMessageDialogFragment` hoặc `DeleteMessageDialogFragment` (xác nhận) |
| Nhận sự kiện | `ChatViewModel` xử lý `MESSAGE_EDITED` và `MESSAGE_DELETED`: thay tin cùng `id` (không xóa dòng); tin thu hồi hiện "Tin nhắn đã được thu hồi" nghiêng, mờ; tin đã sửa có nhãn "đã chỉnh sửa" |
| Danh sách cuộc trò chuyện | Tin cuối là ảnh hiện "[Ảnh]", đã thu hồi hiện "Tin nhắn đã được thu hồi" (`MessagesViewModel`) |

Tin ảnh không có nút Sửa; thẻ lịch hẹn (tin chữ mã hóa) cũng không sửa bằng chữ, dùng nút "Thay đổi" của thẻ. Chưa làm: bấm vào ảnh để xem toàn màn hình.

**Các trường mới của tin (`message`, ở mọi API lịch sử và mọi sự kiện):** `type` (`TEXT` hoặc `IMAGE`), `imageUrl` (ảnh của tin `IMAGE`, tải bằng Glide; `null` với tin chữ), `editedAt` (có giá trị thì hiện nhãn "đã chỉnh sửa"), `deleted` (`true` thì hiện "Tin nhắn đã được thu hồi" **ở đúng chỗ đó**, `content` rỗng và `imageUrl` `null`). Tin cũ có `type = TEXT`, `editedAt = null`, `deleted = false`. Danh sách cuộc trò chuyện (`lastMessage`) cũng có các trường này: tin cuối là ảnh thì hiện "[Ảnh]", đã thu hồi thì hiện "Tin nhắn đã được thu hồi". Tin đã thu hồi **không tính vào `unreadCount`**.

**Gửi ảnh:** `POST /api/conversations/{id}/images?clientMsgId=<mã app đặt>`, `multipart/form-data`, một phần tên **`file`** (JPEG hoặc PNG, tối đa **2 MB**, mỗi cạnh 64 đến 4096 điểm ảnh; nén bằng `ImageCompressor` như ảnh đại diện, mục 5.2). `clientMsgId` cùng dạng và cùng ý nghĩa chống trùng như tin chữ (1 đến 40 ký tự chữ, số, `-`, `_`): hiện tin ảnh ở trạng thái `SENDING` ngay, gửi lại khi lỗi mạng với **đúng `clientMsgId` cũ** (server trả lại tin đã có, không tải ảnh lên lần nữa). Trả `200` kèm `message` (`type = IMAGE`, `imageUrl`). Người kia nhận WS `MESSAGE` (hoặc FCM `MESSAGE` với `preview = "Đã gửi một ảnh"` và `messageType = IMAGE`); các máy khác của bạn nhận `ACK`. Server thu nhỏ cạnh dài tối đa 1600 điểm ảnh (giữ tỉ lệ) và xóa EXIF. Lỗi: `400 INVALID_IMAGE`, `403 BLOCKED`, `404 NOT_FOUND`, `409 CLIENT_MSG_ID_REUSED`, `413`, `429` (tối đa **10 ảnh mỗi 10 phút**), `502 IMAGE_UPLOAD_FAILED` (Cloudinary lỗi, chưa gửi gì, cho thử lại), `503 STORAGE_UNAVAILABLE`.

**Sửa tin chữ:** `PUT /api/conversations/{id}/messages/{messageId}` với `{"content": "..."}` (1 đến 1000 ký tự, như khi gửi). Chỉ sửa được **tin chữ của chính mình**, **trong 15 phút** sau khi gửi, tin **chưa thu hồi**, và hai người **không đang chặn nhau**. Trả `200` kèm tin mới; nội dung giống hệt thì không làm gì. **Cả hai người, mọi thiết bị (kể cả máy vừa sửa) nhận WS `MESSAGE_EDITED`** kèm `message`: thay tin cùng `id`. Lỗi: `400 VALIDATION_ERROR`, `403 NOT_SENDER` (tin của người kia) hoặc `BLOCKED`, `404 NOT_FOUND`, `409 MESSAGE_DELETED`, `409 NOT_EDITABLE` (tin ảnh), `409 EDIT_WINDOW_PASSED` (quá 15 phút: nên ẩn nút Sửa ở tin quá 15 phút để khỏi gặp lỗi này). Bản gốc không bao giờ trả cho người dùng.

**Thu hồi tin:** `DELETE /api/conversations/{id}/messages/{messageId}`, **bất kỳ lúc nào**, tin chữ hay ảnh, **chỉ tin của chính mình**, làm được cả khi đang chặn nhau. Trả `200` kèm tin ở dạng đã thu hồi (`deleted = true`); bấm lặp lại vô hại. Cả hai người, mọi thiết bị nhận WS `MESSAGE_DELETED`: **giữ chỗ tin** và hiện "Tin nhắn đã được thu hồi", đừng xóa dòng đó khỏi Room. Lỗi: `403 NOT_SENDER`, `404 NOT_FOUND`, `429`, `502 MESSAGE_DELETE_FAILED` (không xóa được ảnh trên Cloudinary, tin giữ nguyên, cho thử lại). Ảnh và nội dung bị **xóa thật** trên server, trừ khi người kia đã từng báo cáo người gửi (khi đó chỉ bị ẩn, admin còn thấy để xử lý báo cáo). **Thông báo đẩy đã hiện ở máy người kia trước đó không bị cập nhật hay gỡ** (chỉ app mở mới thấy tin đã sửa hoặc thu hồi).

**Nối lại mạng:** không có "lấy bù" riêng cho sửa và thu hồi. Mục 6.5 đã bắt tải lại trang tin mới nhất; trang đó đã phản ánh sửa và thu hồi, nên cứ **thay tin cũ trong Room bằng tin server trả (theo `id`)**, đừng chỉ thêm tin mới. Thu hồi tin cũ hơn trang đầu thì app thấy khi cuộn tới (hoặc khi nhận `MESSAGE_DELETED` lúc đang online).

### 6.5 Lấy bù tin (BẮT BUỘC)
WebSocket **không giữ tin** cho người đang mất mạng. Tại `onConnected`:
1. `GET /api/conversations` (cập nhật danh sách, số chưa đọc).
2. Với cuộc đang mở và các cuộc có tin mới: `GET /api/conversations/{id}/messages?after=<id tin lớn nhất đang có>`, cũ nhất trước, nối đuôi; `hasMore` thì gọi tiếp.
3. Gửi lại các tin `SENDING` với đúng `clientMsgId` cũ (server loại trùng, an toàn).

Cuộn lên xem tin cũ: `...?before=<id tin cũ nhất đang có>&limit=30`.

### 6.6 Chặn
`blockStatus`: `NONE`, `BLOCKED_BY_ME` (hiện nút Bỏ chặn), `BLOCKED_ME` (chỉ hiện dòng đã chặn). Nhắn khi có chặn → `BLOCKED`. Chặn **cả hai chiều**: người bị chặn cũng không nhắn được cho bạn.

### 6.7 Kết bạn ✅

Kết bạn làm **trong màn chat** với người đã có cuộc trò chuyện chung. **Không có tìm kiếm người dùng, không thêm bạn bằng email hay mã.** (Sau này người đã ghép ngẫu nhiên và luyện cùng nhau sẽ có cuộc trò chuyện và nút "Lưu bạn luyện" ở màn kết thúc buổi, dùng lại đúng các API này.) Chi tiết sự kiện và quy tắc ở `docs/websocket.md` mục 11.

| Việc | API | Ghi chú |
|---|---|---|
| Bấm "Kết bạn" | `POST /api/conversations/{id}/friend-request` | Trả tóm tắt cuộc trò chuyện với `friendStatus` mới |
| Bấm "Chấp nhận" | `POST /api/conversations/{id}/friend-request/accept` | Từ popup, màn Thông báo hoặc màn chat |
| Bấm "Từ chối" | `POST /api/conversations/{id}/friend-request/decline` | |
| Xác nhận "Hủy bạn" | `DELETE /api/conversations/{id}/friend` | Cuộc trò chuyện và tin nhắn vẫn còn |
| Nhận lời mời, "đã là bạn", "bị từ chối" tức thời | WebSocket `SUBSCRIBE /user/queue/friend` | Đăng ký cùng lúc với `/user/queue/dm` |

Nút ở màn chat theo `friendStatus` (lấy từ `GET /api/conversations` hoặc kết quả các API trên):

| `friendStatus` | Hiển thị |
|---|---|
| `NONE` | Nút **Kết bạn**; nút gọi bị làm mờ |
| `REQUEST_SENT` | "Đã gửi lời mời" (không bấm được) |
| `REQUEST_RECEIVED` | Hai nút **Chấp nhận / Từ chối** |
| `FRIENDS` | Như Messenger: bật nút gọi, có menu "Hủy bạn" |

Sự kiện `/user/queue/friend` (đọc `type`; `user` là **người kia**):
- `FRIEND_REQUEST`: popup "**user** muốn kết bạn" (Chấp nhận / Từ chối).
- `FRIEND_ACCEPTED`: popup "Hai bạn đã là bạn". Nếu popup lời mời đang hiện thì **đè lên** nó và bỏ nút. Cả hai bên đều nhận (kể cả hai người cùng bấm "Kết bạn").
- `FRIEND_DECLINED`: thông báo "**user** đã từ chối kết bạn"; nút trở về "Kết bạn".

Cần nhớ:
- **Bên nhận luôn được hỏi lại.** Người kia **đã mời mình** mà mình bấm "Kết bạn" thì thành bạn ngay (`FRIENDS`).
- Bấm "Kết bạn" lặp lại vô hại. Bị từ chối thì gửi lại được **ngay**, không giới hạn số lần.
- **Hủy bạn không có sự kiện:** người kia thấy trạng thái mới khi tải lại danh sách cuộc trò chuyện (nên tải lại khi mở màn Tin nhắn và khi nối lại WebSocket).
- Lỗi: `403 BLOCKED` (đang chặn nhau: không gửi, không chấp nhận được), `409 NO_PENDING_REQUEST` (không còn lời mời để chấp nhận/từ chối: tải lại trạng thái), `404 NOT_FOUND`.
- Người nhận đang offline không nhận được popup; lời mời vẫn hiện là `REQUEST_RECEIVED` trong danh sách, kèm thông báo đẩy FCM `FRIEND_REQUEST` (mục 10.2) và một dòng trong màn Thông báo (mục 6.9).

---

### 6.8 Gọi video cho bạn bè ✅ (Module 5c)

Hai người đã là bạn (`friendStatus == FRIENDS`, mục 6.7) và không chặn nhau thì gọi video được ("Mời luyện lại" và nút gọi trong màn chat là **một**). Hình và tiếng đi **thẳng giữa hai máy qua SDK Agora**; backend chỉ lo **lời mời** (ai gọi ai, nhận, từ chối, kết thúc), **ký token** vào phòng và **ghi phút luyện**. Chi tiết kênh WebSocket ở `docs/websocket.md` mục 12.

**Trước khi làm:** cần `google-services.json` (đã có, Firebase) và App ID của dự án Agora (bạn backend đưa). Server chưa cấu hình Agora thì bấm gọi trả `503 CALL_NOT_CONFIGURED`.

> **Đã làm sẵn trong app (gói `call/`):** `CallController` giữ cả cuộc gọi (sống ngoài màn hình, nên sang màn khác vẫn nghe tiếng), `CallSignals` là quy tắc chuyển trạng thái khi nhận sự kiện (thuần, có test `CallSignalsTest`), `AgoraCall` bọc SDK Agora (`io.agora.rtc:full-sdk` 4.6.4), `CallForegroundService` giữ micro và camera khi ra nền, `CallFragment` chỉ là giao diện. `data/CallRepository` gọi bốn API cuộc gọi. **App KHÔNG cần App ID riêng**: `agora.appId` do server trả. Quyền camera và micro xin ở `MainActivity.withCallPermissions` trước khi gọi hoặc nhận.
>
> **Cách dùng:** đoạn chat gọi `CallController.get().start(conversationId, peerId, name, avatarUrl)`, `MainActivity` tự mở màn gọi khi cuộc gọi đi, cuộc gọi đến hoặc vừa được nhận. Cuộc gọi đến qua WebSocket tự hiện màn trả lời có chuông; qua FCM thì chạm thông báo (`MainActivity.EXTRA_OPEN_CALL`), app hỏi `GET /api/calls/{id}` còn đổ chuông không rồi mới hiện. Nút Back lúc đang nói chuyện chỉ thu nhỏ; nút gọi trong đoạn chat đưa quay lại. Người kia rời phòng quá 15 giây thì app gác máy hộ.
>
> **Báo mic/camera đã nối** (`call/CallMediaSync`, gửi lại trạng thái sau khi nối lại mạng; xem "Báo mic và camera" bên dưới). **Chưa có:** tự đổi sang loa ngoài/tai nghe; nhiều thiết bị cùng tài khoản (xem quy tắc bên dưới).

| Bước | Người gọi | Người được gọi |
|---|---|---|
| 1 | Bấm gọi: `POST /api/conversations/{id}/call` → `callId`, `status`. Hiện màn "Đang mời..." toàn màn hình, đếm ngược tới `expiresAt` (60 giây) | Nhận WS `INVITE` (app mở) hoặc FCM `CALL_INVITE` (app tắt hoặc ở nền) → popup + chuông |
| 2a | Nhận WS `ACCEPTED` kèm `agora` → **vào phòng** | Bấm Trả lời: `POST /api/calls/{callId}/accept` → kết quả có `agora` → **vào phòng** |
| 2b | Nhận WS `REJECTED` → "chưa thể nhận lúc này" | Bấm Từ chối: `POST /api/calls/{callId}/reject` |
| 2c | Bấm Hủy: `POST /api/calls/{callId}/end` | Nhận WS `CANCELLED` (hoặc FCM `CALL_CANCEL` khi app ở nền) → tắt popup và chuông |
| 2d | Nhận WS `EXPIRED` → "chưa thể nhận lúc này" | Nhận WS `EXPIRED` (hoặc FCM `CALL_CANCEL`) → tắt popup |
| 3 | Bấm tắt máy: `POST /api/calls/{callId}/end` | Nhận WS `ENDED` → rời phòng, về màn trước |

**Vào phòng Agora:** đưa đúng các giá trị trong `agora` cho SDK: khởi tạo bằng `appId`, rồi `joinChannel(token, channel, uid, ...)`. `uid` **phải đúng số** server trả (bằng mã người dùng của mình), token chỉ hợp lệ cho đúng `channel` và `uid` đó. Token sống khoảng **1 giờ**: khi SDK báo `onTokenPrivilegeWillExpire`, gọi `GET /api/calls/{callId}` lấy `agora.token` mới rồi `renewToken`.

**Báo mic và camera (đang gọi):** khi người dùng bật hoặc tắt mic, camera, gọi `PUT /api/calls/{callId}/status` với `{"mic": false}` hoặc `{"camera": true}` hoặc cả hai (gửi trường nào đổi trường đó, phải có ít nhất một, nếu không `400 VALIDATION_ERROR`). Trả `204`. Người kia nhận WS `PEER_MEDIA` ở `/user/queue/call` với `mic`, `camera` là **trạng thái đầy đủ hiện tại của bạn** (`true` bật, `false` tắt, `null` chưa báo lần nào) để hiện biểu tượng "đối phương tắt mic"; bạn không nhận lại sự kiện của chính mình. Mở lại app giữa cuộc gọi (hoặc vừa nối lại mạng) thì đọc `peerMic`, `peerCamera` trong `GET /api/calls/{callId}` (`null` = người kia chưa báo gì: coi như đang bật). Lỗi: `409 CALL_NOT_ACCEPTED` (cuộc gọi còn đổ chuông hoặc đã kết thúc), `404 CALL_NOT_FOUND`. Trạng thái tính riêng cho **từng cuộc gọi**: cuộc mới bắt đầu lại từ chưa báo. Hình và tiếng vẫn đi qua SDK Agora, API này chỉ để hai bên hiện đúng biểu tượng. Cùng kiểu với `PUT /api/match/sessions/{id}/status` của buổi ghép cặp (mục 6.10).

**Trạng thái `status` trong kết quả:** `RINGING` (đang đổ chuông), `ACCEPTED` (đang gọi), `ENDED`, `REJECTED`, `CANCELLED`, `EXPIRED`, `BUSY`. Cuộc đổ chuông đã quá hạn được báo `EXPIRED` ngay khi hỏi lại.

**Kết quả của bấm gọi** (xem `status` và mã HTTP):
- `201 RINGING`: đang đổ chuông.
- `201 BUSY`: người kia đang ở cuộc gọi khác, **không đổ chuông** → hiện "chưa thể nhận lúc này". Họ có mục "cuộc gọi lỡ".
- `200 RINGING`: bạn đã đang mời người này (bấm lặp lại), trả lại đúng cuộc đó.
- `200 ACCEPTED`: người kia **vừa gọi bạn cùng lúc**, hệ thống tự nhận cuộc gọi của họ → vào phòng ngay bằng `agora` trong kết quả.
- Lỗi: `403 NOT_FRIENDS` (chưa là bạn hoặc đã hủy bạn), `403 BLOCKED`, `404 NOT_FOUND`, `409 ALREADY_IN_CALL` (bạn đang ở cuộc gọi khác), `503 CALL_NOT_CONFIGURED`.

**Nhận, từ chối, kết thúc** trả lỗi `409` khi trạng thái đã đổi: `CALL_EXPIRED` (quá 60 giây), `CALL_NOT_RINGING` (người gọi vừa hủy hoặc cuộc đã đóng) → chỉ cần **tắt popup**, đừng báo lỗi dọa người dùng. `403 NOT_CALLEE` (người gọi bấm nhận), `409 NOT_CALLER` (người được gọi bấm `end` khi còn đổ chuông: dùng `reject`). Bấm lặp lại (hai máy, bấm đúp) đều vô hại.

**Thông báo đẩy FCM (tin dữ liệu, không phải *notification message*):**

| `type` | Khi nào | Trường dữ liệu (`data`, toàn chuỗi) | App làm gì |
|---|---|---|---|
| `CALL_INVITE` | Có người gọi (ưu tiên cao, hết hạn sau ≤ 60 giây) | `callId`, `conversationId`, `callerId`, `callerName`, `callerAvatar` (rỗng nếu chưa có), `expiresAt` | Dựng màn cuộc gọi đến + chuông (mục 10.1). **Trước khi hiện, nên gọi `GET /api/calls/{callId}`** xem còn `RINGING` không (tin có thể tới muộn) |
| `CALL_CANCEL` | Cuộc gọi không còn đổ chuông: người gọi hủy, hết 60 giây, bị chặn giữa chừng, **hoặc người nhận đã nhận / từ chối trên một máy khác của họ** | `callId` | Tắt thông báo cuộc gọi đến và chuông của `callId` đó |

App đang mở có thể nhận **cả** WebSocket lẫn FCM cho cùng một cuộc gọi: **chống trùng theo `callId`**.

**Một tài khoản đăng nhập trên nhiều máy:** cuộc gọi đến đổ chuông trên **mọi** máy đã đăng ký mã thiết bị. Khi người nhận bấm Nhận hoặc Từ chối trên một máy, server gửi FCM `CALL_CANCEL` tới **mọi máy của người nhận** để các máy còn lại (kể cả app đang tắt) ngừng đổ chuông; máy đang mở app thì nhận thêm WS `ACCEPTED` hoặc `REJECTED`. **Chính máy vừa bấm cũng nhận `CALL_CANCEL`** (server không biết máy nào bấm): chỉ gỡ thông báo cuộc gọi đến theo `callId`, **không được** coi đó là cuộc gọi bị hủy hay tự kết thúc cuộc gọi đang diễn ra. Nếu hai máy bấm Nhận gần như cùng lúc, cả hai đều nhận `200` kèm thông tin vào phòng (Nhận lặp lại là hợp lệ), nên máy nào vào phòng sau sẽ thế chỗ máy kia trong Agora (cùng `uid`); app nên tắt popup ngay khi nhận `ACCEPTED` từ máy khác mà mình chưa bấm.

**Đăng ký mã thiết bị (bắt buộc để nhận cuộc gọi khi app tắt):** `POST /api/notifications/register-token` với `{"fcmToken": "..."}` sau mỗi lần đăng nhập, mỗi lần mở app và trong `onNewToken`. Trước khi đăng xuất gọi `POST /api/notifications/unregister-token` để tài khoản cũ không còn nhận cuộc gọi trên máy này.

**Quy tắc cần biết:**
- **Bận** = đang nói chuyện, hoặc đang có cuộc đổ chuông chưa hết hạn, ở bất kỳ cuộc trò chuyện nào (cả vai người gọi lẫn người nhận). Người đang bận không gọi thêm được (`409 ALREADY_IN_CALL`).
- **Cuộc gọi lỡ:** người gọi hủy, hết 60 giây, hoặc người được gọi đang bận → người được gọi có mục `MISSED_CALL` trong màn Thông báo (mục 6.9). Từ chối thì **không** ghi. Nút "Mời luyện lại" ở mục đó chính là gọi lại bằng API trên.
- **Phút luyện:** tính từ lúc nhận tới lúc kết thúc, tự cộng vào "Mục tiêu hôm nay" của **cả hai** (mục 5.4); dưới 30 giây không tính. Chi tiết buổi luyện hiện tên người kia, kind `HUMAN`.
- **Chặn giữa chừng** (nút Chặn trong màn gọi): cuộc đang đổ chuông bị hủy, cuộc đang gọi bị kết thúc, cả hai nhận sự kiện. Phút đã nói vẫn được tính.
- **Máy sập giữa cuộc:** server không biết (tiếng đi thẳng giữa hai máy). Khi SDK báo người kia đã rời phòng (`onUserOffline`) quá khoảng **15 đến 20 giây** thì gọi `POST /api/calls/{callId}/end`. Dự phòng: cuộc đang gọi quá **2 giờ** server tự kết thúc (và **không** ghi phút luyện cho cuộc đó vì không biết đã nói bao lâu).
- **Nhiều thiết bị cùng tài khoản:** chuông kêu trên mọi máy; máy nhận sẽ vào phòng. Máy còn lại nhận WS `ACCEPTED` **không có** `agora` (đó là dấu hiệu "máy khác đã nhận" → tắt chuông). Chưa làm kỹ hơn ở giữa kỳ.
- **Báo cáo người dùng** trong màn gọi: `POST /api/reports` với `conversationId` (quy tắc ở mục 6.10, phần Báo cáo); app đã có `call/ReportUserBottomSheetFragment`.

**Thử mà không cần hai điện thoại:** dùng Swagger (đăng nhập hai tài khoản ở hai tab, làm bạn, gọi bằng tài khoản này và nhận bằng tài khoản kia). Phần Agora cần App ID thật nên thử trên máy thật hoặc máy ảo có camera giả.

### 6.9 Thông báo ✅ (màn Thông báo)

Màn Thông báo lấy dữ liệu từ server thay cho `NotificationSampleData`.

> **Đã làm sẵn trong app:** `data/NotificationRepository`, `notifications/NotificationsViewModel` và `NotificationsFragment` (danh sách phân trang, lọc Chưa đọc, đánh dấu đã đọc, Chấp nhận / Từ chối kết bạn ngay trên thẻ, chạm thẻ để mở đoạn chat, công tắc "Bật thông báo khi không mở app" đồng bộ `pushEnabled`). Danh sách tự cập nhật khi nhận sự kiện kết bạn hoặc cuộc gọi qua WebSocket. "Mời luyện lại" gọi video lại ngay qua `CallController` (đang có cuộc gọi thì chỉ đưa về màn gọi). Hiện server ghi bốn loại thông báo (xem bảng); các loại khác (tin nhắn, lên trình độ, hệ thống) làm ở chức năng sau.

| Màn hình | API |
|---|---|
| Mở màn, đổi bộ lọc **Tất cả / Chưa đọc**, cuộn xuống | `GET /api/notifications?unreadOnly=false&before=<id>&limit=30` |
| Chạm một thông báo | `PUT /api/notifications/{id}/read` (204) |
| Sheet tùy chọn: **Đánh dấu tất cả đã đọc** | `PUT /api/notifications/read-all` (204) |
| Chấm đỏ / số chưa đọc ở thanh dưới | `unreadCount` trong kết quả của `GET /api/notifications` (gọi `limit=1` cho rẻ) |

**Kết quả:** `{ "items": [...], "hasMore": false, "unreadCount": 3 }`, mới nhất trước. Mỗi dòng: `id`, `type`, `actor` (người gây ra, `{id, displayName, avatarUrl}`; null nếu họ đã xóa tài khoản), `conversationId`, `resolved`, `read`, `createdAt`.

| `type` | Câu chữ gợi ý | Nút | Khi bấm |
|---|---|---|---|
| `FRIEND_REQUEST` | "**actor** muốn kết bạn với bạn" | **Chấp nhận / Từ chối** chỉ khi `resolved == false`, sau khi xử lý thì ẩn | `POST /api/conversations/{conversationId}/friend-request/accept` hoặc `.../decline` (mục 6.7) |
| `FRIEND_ACCEPTED` | "Hai bạn đã là bạn" | Không | Mở chat của `conversationId` |
| `FRIEND_DECLINED` | "**actor** đã từ chối kết bạn" | Không | Mở chat của `conversationId` |
| `MISSED_CALL` | "Bạn đã lỡ cuộc gọi luyện nói từ **actor**" (badge cuộc gọi lỡ) | **Mời luyện lại** | `POST /api/conversations/{conversationId}/call` (mục 6.8) |
| `LEVEL_UP` | "Chúc mừng! Bạn đã lên trình độ **toLevel**" kèm "**fromLevel** → **toLevel**" | Không (hoặc "Xem tiến độ") | Mở màn Tiến bộ. Thông báo này **không có `actor` và không có `conversationId`**; `fromLevel` và `toLevel` chỉ có ở loại này |

**Phân trang theo `id`, không theo số trang:** trang đầu bỏ trống `before`; muốn xem cũ hơn thì truyền `before` = `id` của dòng **cuối** danh sách khi `hasMore == true`. Nhờ vậy thông báo mới tới trong lúc đang cuộn không làm trùng hay sót dòng. `limit` từ 1 đến 100, mặc định 30.

**Nhóm "Hôm nay / Hôm qua / Cũ hơn" làm ở app** từ `createdAt` (giờ UTC, đổi sang giờ máy khi hiện).

**Tin nhắn KHÔNG nằm trong màn Thông báo (đã chốt):** tin mới chỉ báo bằng popup thông báo đẩy FCM `MESSAGE` (khi không mở app) và bằng màn Tin nhắn, không có dòng `MESSAGE` nào trong `GET /api/notifications`; loại `SYSTEM` cũng chưa có. App coi mọi `type` lạ là "Thông báo mới" như hiện nay.

**Việc nên làm:**
- Chạm một thông báo là gọi `read` rồi cập nhật cục bộ (đừng đợi tải lại). Chấp nhận hay từ chối lời mời **không** tự đánh dấu đã đọc: gọi thêm `read` nếu muốn.
- Tải lại danh sách khi mở màn và khi nhận sự kiện WebSocket `FRIEND_REQUEST`, `FRIEND_ACCEPTED`, `FRIEND_DECLINED` (mục 6.7) hoặc `ENDED`, `EXPIRED`, `CANCELLED` (mục 6.8): đó là lúc thông báo mới được ghi.
- Công tắc "Bật thông báo khi không mở app" trong sheet tùy chọn tương ứng với `pushEnabled` trong cài đặt (mục 5.3).
- Tin nhắn mới **không** nằm trong danh sách này (chỉ có thông báo đẩy FCM, xem mục 10.2). Thông báo cũ hơn 90 ngày bị server xóa.

### 6.10 Luyện với người (ghép cặp) ✅ (Module 2, Bước A; backend xong, app đã nối nút "+" ngày 15/11/2026)

Cần App ID Agora trên server (như mục 6.8) và **đã nối WebSocket** (mục 6.2): server coi "đang kết nối WebSocket" là "đang online". Chi tiết sự kiện ở `docs/websocket.md` mục 13.

| Màn hình | API |
|---|---|
| Mở màn Luyện với người: hỏi xem mình đang chờ / đang trong buổi / rảnh (cả khi mở lại app) | `GET /api/match/current` |
| Chip chủ đề | `GET /api/topics` (`code`, `name`). **Danh sách do admin quản lý** (thêm, đổi tên, ẩn, đổi thứ tự trên web admin), app không giữ danh sách cứng: gọi mỗi lần mở màn và vẽ nút theo đúng thứ tự trả về |
| Bộ lọc | `GET /api/match/preferences`, `PUT /api/match/preferences` (`matchSame`, `matchLower`, `matchHigher`, `topics` tối đa 5; ít nhất một cờ trình độ phải bật) |
| Bấm **Bắt đầu** | `POST /api/match/join` → `WAITING` hoặc `MATCHED` |
| Bấm **Hủy** khi đang tìm | `POST /api/match/leave` → `IDLE` (nếu trả `MATCHED` thì vừa được ghép đúng lúc: vào phòng) |
| Bấm **Next** | `POST /api/match/sessions/{sessionId}/next` → `WAITING` hoặc `MATCHED` |
| Bấm **Kết thúc** | `POST /api/match/sessions/{sessionId}/end` → `{sessionId, reason, durationSeconds, conversationId}` |
| Bật/tắt **mic**, **camera** của mình | `PUT /api/match/sessions/{sessionId}/status` với `{"mic":false}` và/hoặc `{"camera":true}` (204) |
| **👍 / 👎** ở màn kết thúc buổi | `POST /api/match/sessions/{sessionId}/rating` với `{"rating":1}` hoặc `{"rating":-1}` (204; chỉ sau khi buổi kết thúc) |
| **Báo cáo** người kia | `POST /api/reports` với `{"sessionId":"...","reason":"HARASSMENT","description":"..."}` (201) |
| **Chặn** người kia | `POST /api/conversations/{conversationId}/block` (mục 6.6): buổi đang diễn ra kết thúc ngay |

**Cách app đã nối (15/11/2026), để người sau đọc code:**
- `match/MatchController` (singleton, như `CallController`) giữ trạng thái buổi ghép (`MatchState`: IDLE, SEARCHING, MATCHED, ENDED) và gọi `MatchRepository`; nhận `MATCH_FOUND` ở `/user/queue/match` và `PEER_DISCONNECTED/PEER_RECONNECTED/PEER_MEDIA/SESSION_ENDED` ở `/user/queue/session` qua `ChatRealtime`. Quy tắc thuần (không cần Android) nằm ở `MatchSignals`, `MatchRange` và có test JVM.
- Màn: `FindPartnerFragment` (bộ lọc, nút "Tìm bạn luyện"), `FindingPartnerFragment` (đang tìm, hủy), `MatchRoomFragment` (phòng Agora dùng lại `AgoraCall`), `MatchEndedFragment` (kết thúc, đánh giá, lưu bạn, nhắn tin, báo cáo, chặn, tìm tiếp). Điều hướng gom ở `MatchNavigation.route`, gọi từ `MainActivity`.
- Server bắt buộc có WebSocket đang mở: bấm tìm thì app nối WS trước (chờ tối đa 8 giây), đang tìm thì hỏi `GET /api/match/current` mỗi 6 giây phòng mất sự kiện, nối lại thì tự đồng bộ.
- **Bộ lọc trình độ khớp một-một với server:** ba nút "Cùng bậc / Thấp hơn / Cao hơn" (chọn nhiều, luôn phải bật ít nhất một) là ba cờ `matchSame`, `matchLower`, `matchHigher`. Server ghép theo **bậc** (A, B, C), "thấp hơn" là mọi bậc thấp hơn, "cao hơn" là mọi bậc cao hơn. Dòng "Ghép cùng với người từ ... đến ..." tính theo các nút đang bật (bỏ "Cùng bậc" mà bật cả hai nút kia thì ra hai dải, ví dụ "A1 đến A2 và từ C1 đến C2").
- Đã thử trên máy ảo (người kia là script có WebSocket thật nhưng **không vào phòng Agora**, nên chưa thấy hình/tiếng của người kia): chờ rồi được ghép, vào hàng đợi khi người kia đã chờ sẵn, bộ lọc trình độ (người bậc A không ghép được với người chỉ nhận "cao hơn" ở bậc B, người bậc C thì ghép được), chủ đề do admin thêm, ẩn và đổi thứ tự trên web admin hiện đúng ở app và ghép theo chủ đề mới (tên chủ đề hiện trong phòng), hủy tìm kiếm, mic/camera, người kia mất kết nối (buổi bị kết thúc sau ~30 giây), người kia kết thúc, người kia Next, mình Next, mình kết thúc, đánh giá 👍, mở chat từ màn kết thúc, Lịch sử luyện tập có dữ liệu thật. Chưa thử: hai điện thoại thật, thông báo đang trong buổi, mất mạng giữa buổi, Azure.

**Chat trong lúc gọi chính là chat riêng (mục 6.4), không có chat riêng của phòng:** dùng `session.conversationId` để gửi `SEND /app/dm/send`, nhận ở `/user/queue/dm`, lấy lịch sử bằng `GET /api/conversations/{id}/messages` (như mọi cuộc trò chuyện khác), và báo "đang nhập" bằng `SEND /app/dm/typing` (mục 6.4). Hai người **chưa là bạn vẫn nhắn được, kể cả sau khi buổi kết thúc**.

**Danh sách tin nhắn (mục 6.1) ẩn cuộc trò chuyện do ghép cặp tạo** nếu chưa có tin nào, chưa kết bạn và không còn trong một buổi: bấm Next liên tục không làm danh sách đầy cuộc trò chuyện rỗng. Có tin đầu tiên (hoặc kết bạn) thì nó hiện ra. Khi đang trong buổi, mở thẳng khung chat bằng `session.conversationId`, đừng tìm trong danh sách.

**Luồng:** bấm Bắt đầu → nếu `status` là `MATCHED` thì vào phòng ngay bằng `session.agora` (giống mục 6.8: `appId`, `channel`, `uid`, `token`, `RtcEngine.joinChannel`). Nếu `WAITING` thì hiện "Đang tìm bạn luyện..." (đếm từ `waitingSince`) và chờ sự kiện `MATCH_FOUND` ở `/user/queue/match`, rồi vào phòng bằng `session.agora` trong sự kiện. Khi buổi kết thúc (mình bấm hoặc nhận `SESSION_ENDED` ở `/user/queue/session`): rời phòng, hiện màn kết thúc với `durationSeconds` và nút **Lưu bạn luyện** (`POST /api/conversations/{conversationId}/friend-request`, mục 6.7), **Nhắn tin**, **Chặn** (mục 6.6) bằng `conversationId`.

**Quy tắc cần biết:**
- **Ghép theo trình độ hai chiều:** mỗi bên phải nằm trong phạm vi chấp nhận của bên kia. Bậc là A (A1, A2), B (B1, B2), C (C1, C2). Mặc định chỉ ghép cùng bậc. Chủ đề trùng được ưu tiên; chờ khoảng 12 giây mà chưa có ai trùng thì server nới sang chủ đề bất kỳ (`session.topic` là `null` khi không có chủ đề chung).
- **Không ghép với người đã chặn nhau, và không ghép lại người đã từng luyện chung.**
- **"Bận":** đang chờ ghép hoặc đang trong buổi thì bạn bè gọi mình bị ghi `BUSY`, và mình bấm gọi bạn bè bị `409 ALREADY_IN_CALL`. Ngược lại, đang trong cuộc gọi bạn bè mà bấm tìm bạn luyện thì `409 ALREADY_IN_CALL`. Bấm tìm lặp lại vô hại.
- **Mất kết nối:** đang chờ mà mất WebSocket quá khoảng 10 giây thì bị rút khỏi hàng đợi (nối lại phải bấm tìm lại; hỏi `GET /api/match/current` để biết). Đang trong buổi: người kia mất kết nối thì mình nhận `PEER_DISCONNECTED`; quá khoảng 30 giây buổi kết thúc (`SESSION_ENDED`, `reason` = `DISCONNECT`). Khi SDK Agora báo người kia rời phòng quá 15 đến 20 giây, gọi `end`.
- **Token** sống 1 giờ: gọi lại `GET /api/match/current` để lấy token mới rồi `renewToken`.
- **Phút luyện** của buổi từ 30 giây trở lên tự cộng vào Mục tiêu hôm nay của **cả hai** khi kết thúc. Cuộc trò chuyện của hai người **có ngay từ lúc ghép**, không đợi buổi kết thúc.
- **Mic/camera của đối phương:** hiện biểu tượng "đối phương tắt mic" từ sự kiện `PEER_MEDIA` ở `/user/queue/session` (`mic`, `camera` = `true` bật, `false` tắt, `null` chưa báo). Mở lại app giữa buổi thì đọc `session.peerMic`, `session.peerCamera` trong `GET /api/match/current`. Hình và tiếng vẫn đi qua SDK Agora; báo trạng thái chỉ để hai bên khớp biểu tượng sau khi rớt mạng, và mỗi lần bật/tắt nên gọi `PUT .../status` (không cần gọi lúc mới vào phòng nếu để mặc định).
- **Đánh giá:** chỉ sau khi buổi kết thúc (`409 SESSION_NOT_ENDED` nếu còn đang gọi); bấm lại thì ghi đè. Người kia không thấy bạn đánh giá gì, và đánh giá không ảnh hưởng điểm hay trình độ của ai.
- **Báo cáo:** gửi `sessionId` (từ màn kết thúc buổi) hoặc `conversationId` (từ khung chat), đúng một trong hai. `reason`: `INSULT`, `HARASSMENT`, `SPAM`, `OTHER`; `description` tối đa 500 ký tự. Mỗi người báo cáo một buổi một lần (`409 ALREADY_REPORTED` nếu lặp lại), tối đa 10 báo cáo mỗi giờ (`429`). Báo cáo **không tự chặn** và người kia **không được thông báo**: muốn chặn thì gọi thêm API chặn.

### 6.11 Tiến bộ, lịch sử trình độ, lịch sử luyện tập, góp ý ✅ (Module 6)

| Màn hình | API |
|---|---|
| Tiến bộ: chuỗi ngày, số phút Tuần/Tháng/Tất cả, biểu đồ, "B1 → B2, 60%" | `GET /api/progress?days=7` (hoặc `days=30`) |
| Tiến bộ, tab "Tất cả": hành trình trình độ (A2 → B1 → B2 kèm ngày) | `GET /api/users/me/level-history` |
| Lịch sử luyện tập (các buổi ghép ngẫu nhiên đã kết thúc) | `GET /api/history/matches?limit=20&before=...` |
| Gửi góp ý, Báo lỗi | `POST /api/feedback` |

**`GET /api/progress`:** `streak` (giống mục 5.4), `today` (mục tiêu hôm nay), `totals` (số **giây** tuần này, tháng này, tất cả, tách AI và người), `chart` (mỗi ngày một cột, **cũ nhất ở đầu**, đủ `days` ngày kết thúc ở hôm nay: tab Tuần dùng `days=7`, tab Tháng `days=30`) và `level` (tiến độ lên trình độ kế tiếp). Ngày tính theo giờ Việt Nam.
- `level.percent` là trung bình ba điều kiện: `minutes` (số phút nói tích lũy kể từ lần đổi trình độ, mỗi ngày tính tối đa 60 phút), `streak` (chuỗi ngày đạt mục tiêu dài nhất, cần 7 ngày liên tiếp), `score` (điểm AI trung bình). Mỗi điều kiện có `required`, `current`, `percent`, `available` (cả ba hiện đều `true`).
- **`score`:** `current` là điểm trung bình (làm tròn) của **10 buổi AI gần nhất có điểm** và tính cho trình độ (`countsForLevel`), `required` = 80. `percent` = (điểm trung bình / 80) x (số buổi đã có / 10), mỗi tỷ lệ tối đa 100%, nên chưa đủ 10 buổi thì chưa đầy dù điểm cao. **`level.scoreSessions`** cho biết đã có mấy buổi trên số cần (`current` / `required`): hiện "còn thiếu 4 buổi".
- **`level.nextEligibleAt`:** sớm nhất được nâng (lần đổi trình độ gần nhất + 14 ngày). Đã đủ ba điều kiện (100%) mà chưa được nâng thì hiện "Bạn có thể lên trình độ mới từ <ngày>".
- Các con số này do **cùng một đoạn mã** với cơ chế tự nâng tính, nên app thấy 100% thì hệ thống nâng ở buổi AI có điểm kế tiếp.
- Đã ở C2: `level.nextLevel`, `minutes`, `streak`, `score`, `scoreSessions`, `nextEligibleAt` là `null` và `percent = 100`.
- **`skills` ("KỸ NĂNG SO VỚI TUẦN TRƯỚC")**: bốn kỹ năng `grammar`, `vocabulary`, `fluency`, `pronunciation` (phát âm chỉ là ước lượng), mỗi kỹ năng có `thisWeek`, `lastWeek` (điểm trung bình 0 đến 100 của các buổi luyện với gia sư AI có điểm, làm tròn) và `change` = `thisWeek` trừ `lastWeek` (dương là tiến bộ, hiện "+4" hoặc "-2"). Tuần tính từ thứ Hai giờ Việt Nam: tuần này là từ thứ Hai đến bây giờ, tuần trước là cả tuần liền trước. Kèm `sessionsThisWeek`, `sessionsLastWeek` ("dựa trên 3 buổi") và `thisWeekStart`, `lastWeekStart`. **Tuần nào chưa có buổi AI có điểm thì số của tuần đó là `null`, và `change` là `null` khi thiếu một trong hai tuần: hãy ẩn phần so sánh hoặc hiện "sắp có", đừng hiện 0.** Buổi tính theo lúc kết thúc; buổi đã xóa mềm vẫn tính (điểm được giữ lại). Chưa có buổi AI nào thì cả khối là `null` (app hiện "Sẽ có khi bạn luyện với gia sư AI").
- **`averageSkills` ("KỸ NĂNG TRUNG BÌNH" ở màn Hồ sơ)**: `grammar`, `vocabulary`, `fluency`, `pronunciation` (số nguyên 0 đến 100, hoặc `null` nếu kỹ năng đó chưa có mẫu nào) và `sessions` (số buổi được dùng, 0 khi chưa có buổi AI nào có điểm). Là trung bình trên **10 buổi AI có điểm kết thúc gần nhất** (cấu hình `pairup.progress.average-skill-sessions`), không phụ thuộc tuần. Buổi đã xóa mềm vẫn tính. App (`profile/ProfileSkills`, thuần có test) hiện bốn dòng theo thứ tự phát âm, ngữ pháp, từ vựng, lưu loát; kỹ năng `null` hiện "-" và thanh rỗng; chưa có điểm nào thì hiện "Chưa có buổi luyện với gia sư AI nào có điểm", không bịa số. Server cũ chưa có trường này (`null`) cũng xử lý như chưa có.

**`GET /api/users/me/level-history`:** `currentLevel`, `changedAt` và `entries` **cũ nhất ở đầu** (luôn có ít nhất một bước: trình độ chọn lúc đăng ký, `reason = INITIAL`). Các bước `AUTO` xuất hiện khi hệ thống tự nâng trình độ (xem "Tự nâng trình độ" bên dưới). Người dùng **không tự đổi trình độ được**.

**`GET /api/history/matches`:** các buổi ghép ngẫu nhiên đã kết thúc, **mới nhất ở đầu**. Mỗi buổi có `peer` (tên, ảnh), `topic`, `startedAt`, `endedAt`, `durationSeconds` (có thể `null`), `endReason`, `myRating`, `conversationId` và `friendStatus` (`NONE`, `REQUEST_SENT`, `REQUEST_RECEIVED`, `FRIENDS`) để hiện nút "Kết bạn" hay "Mời luyện lại". **Phân trang:** trang đầu không truyền `before`; trang sau truyền `before` = `startedAt` của buổi **cuối** trang trước, chỉ khi `hasMore = true`. `limit` 1 đến 50 (mặc định 20). **Chỉ gồm buổi ghép ngẫu nhiên**: cuộc gọi với bạn bè và buổi luyện với AI không nằm ở đây.

**`POST /api/feedback`:** body `{ "type": "SUGGESTION" | "BUG", "content": "...", "rating": 4, "areas": ["CALL", "NOTIFICATION"] }` (`rating` và `areas` tùy chọn). Nối với `FeedbackFragment`: tab Góp ý gửi `type = SUGGESTION` kèm số sao (`rating` 1 đến 5); tab Báo lỗi gửi `type = BUG` kèm các chip đã chọn (`areas`: `LOGIN`, `MATCHING`, `AI_TUTOR`, `CALL`, `NOTIFICATION`, chọn nhiều được). `content` 1 đến 2000 ký tự. Trả `201` kèm `id`; sai dữ liệu `400 VALIDATION_ERROR`; tối đa 5 lần mỗi giờ (`429`).

**`POST /api/feedback/{id}/screenshot`** (phần "Ảnh chụp màn hình (nếu có)"): gọi **ngay sau** `POST /api/feedback` với `id` vừa nhận, chỉ khi người dùng có chọn ảnh. `multipart/form-data`, một phần tên đúng là `file` (cùng cách tải ảnh đại diện, mục 5.2, kể cả `ImageCompressor`), chỉ **JPEG hoặc PNG**, tối đa **2 MB**, mỗi cạnh từ 64 đến 4096 điểm ảnh. Ảnh chụp màn hình điện thoại để PNG nguyên bản thường quá 2 MB, nên **nén bằng `Bitmap.compress(JPEG, 80, ...)`** trước khi gửi. Server thu nhỏ cho cạnh dài tối đa 1600 điểm ảnh (giữ nguyên tỉ lệ, không cắt) và xóa EXIF. Trả `200` kèm `id` và `screenshotUrl`. Lỗi: `400 INVALID_IMAGE`, `404 NOT_FOUND` (không phải góp ý của bạn), `413 PAYLOAD_TOO_LARGE`, `429` (tối đa 10 ảnh mỗi giờ), `502 SCREENSHOT_UPLOAD_FAILED` (Cloudinary lỗi), `503 STORAGE_UNAVAILABLE`. **Gửi ảnh lỗi thì góp ý đã gửi vẫn còn** (chỉ thiếu ảnh): báo "đã gửi góp ý nhưng chưa đính kèm được ảnh" và cho thử lại ảnh; gửi lại ảnh cho cùng `id` là thay ảnh cũ. Nhóm phát triển xem ảnh ở web admin.

### 6.12 Trạng thái online của bạn bè ✅

Chấm xanh ở danh sách chat, dòng "Online" ở đầu đoạn chat và thẻ "N bạn luyện đang online" ở màn Mục tiêu hôm nay. Chi tiết quy tắc và sự kiện: `docs/websocket.md` mục 14.

| Việc | API |
|---|---|
| Lúc mở màn: người kia đang online không | `peerOnline` trong `GET /api/conversations` và `GET /api/conversations/{id}` |
| Số bạn đang online (màn Mục tiêu hôm nay) | `onlineFriends` trong `GET /api/goals/today` |
| Cập nhật tức thì khi bạn online hoặc offline | WebSocket `/user/queue/presence`: `{"type":"PRESENCE","userId":7,"online":true}` |
| Người dùng tắt hoặc bật "Hiện trạng thái online" | `PUT /api/users/me/settings` với `{"showOnline": false}` (công tắc ở Cài đặt, mục Quyền riêng tư) |

**Ai thấy ai:** chỉ **bạn bè** (`friendStatus = FRIENDS`), và chỉ khi họ đang mở app, chưa tắt công tắc, hai bên không chặn nhau. Người lạ vừa ghép cặp luôn là `false`. Không có "hoạt động lần cuối".

**Cách app đã nối:** `ChatRealtime` đăng ký `/user/queue/presence` và gọi `onPresenceEvent`. `MessagesViewModel` đọc `peerOnline` khi tải danh sách và áp sự kiện bằng `PresenceUpdates` (logic thuần, có test) để đổi chấm của đúng dòng không cần tải lại. `ChatViewModel` lấy `peerOnline` cùng lúc với trạng thái kết bạn (mở màn và mỗi lần nối lại) rồi theo sự kiện; `ChatFragment` hiện hoặc ẩn "Online" và chấm xanh trên avatar. `GoalSummary.onlineFriends` hiện ở thẻ "Luyện với người" của trạng thái "Chưa đạt" khi lớn hơn 0.

**Lưu ý:**
- Online nghĩa là **đang mở app** (app ngắt WebSocket khi ra nền), nên người thu nhỏ app hiện offline.
- Server báo offline **trễ 10 giây** và không báo gì nếu bạn nối lại trong lúc chờ, nên chấm không nhấp nháy khi mạng chập chờn.
- Nối lại WebSocket thì phải tải lại `peerOnline` (sự kiện lỡ lúc mất mạng không được gửi bù). Danh sách chat và đoạn chat đã tự làm việc này.
- Số bạn online ở màn Mục tiêu hôm nay chỉ cập nhật khi tải lại màn, không cập nhật trực tiếp.

## 7. Các module chưa có backend 🚧

> Mọi API bên dưới là **dự kiến theo đặc tả**. Hình dạng chi tiết (tên trường) sẽ chốt khi backend làm; khi đó mục này đổi sang ✅ và có trong Swagger.
> Làm giao diện trước theo mục 9 (dữ liệu giả), đừng chờ.

### 7.1 Kết bạn (Module 5b) ✅

Đã làm: xem mục 6.7. Nút "Lưu bạn luyện" sau buổi ghép ngẫu nhiên dùng lại đúng các API đó, với `conversationId` nhận khi buổi kết thúc (mục 6.10).

### 7.2 Ghép cặp và phòng nói chuyện (Module 2) ✅ (Bước A)

Đã làm đủ: xem mục 6.10 (ghép cặp, bộ lọc, Next, kết thúc, mic/camera, đánh giá 👍/👎, báo cáo, chặn).

### 7.3 Dịch tin nhắn (Module 3) ✅
**Chat trong phòng không có kênh riêng** (đã chốt): chat lúc gọi chính là tin nhắn riêng với `session.conversationId` (mục 6.10), nên các kênh `/app/chat/*` và API `/api/chat/*` trong bản phác thảo cũ **không làm**. Phần còn lại của Module 3 là dịch, làm **trên máy**: ML Kit Language ID để đoán ngôn ngữ, ML Kit Translation để dịch. Không cần API.

Đã làm ngày 15/11/2026:
- `chat/ChatTranslation.java`: nhận diện ngôn ngữ nguồn (bỏ qua tiếng Việt, "und" và ngôn ngữ ML Kit chưa hỗ trợ), dịch sang tiếng Việt, nhớ kết quả theo nội dung tin bằng `LruCache` và gộp các lần gọi trùng.
- `chat/ChatViewModel`: giữ bản dịch và trạng thái mở/ẩn theo khóa tin, nên danh sách dựng lại (tin mới, đang nhập, đã xem) không làm mất; tin bị sửa thì xóa bản dịch cũ và nhận diện lại.
- Hàng "Dịch" hiện ở **mọi tin chữ không phải tiếng Việt**, cả tin nhận lẫn tin gửi; tin ảnh, tin đã thu hồi và thẻ lịch hẹn không có hàng này. Chạm lần đầu hiện "Đang dịch…"; lần đầu với một ngôn ngữ, ML Kit tải bộ dịch qua `DownloadManager` (khoảng 35 MB cho en→vi), sau đó dịch ngoại tuyến. Lỗi thì hiện "Không dịch được, chạm để thử lại".
- Không cần quyền mới; máy cần có Google Play Services.

Bộ dịch nằm trong `no_backup/com.google.mlkit.translate.models/` của app; xóa dữ liệu app thì phải tải lại.

### 7.4 Gia sư AI (Module 4) ✅
> **Đã nối 18/11/2026** (trừ các mục ghi "chưa nối" trong bảng dưới). API chính thức theo đặc tả `PairUp-v2-DacTa-Module.md` (Module 4, Module 8).
>
> **Cách app làm** (để người sau không phải đoán):
> - `data/AiRepository` gọi các API thường (chủ đề, bắt đầu, tiếp tục, kết thúc, nhận xét, lịch sử, bộ nhớ). Hội thoại đi qua `ChatRealtime` (cùng một kết nối STOMP với tin nhắn): đăng ký `/user/queue/ai`, `Listener.onAiEvent`, gửi `sendAiSay` / `sendAiHint` / `sendAiInterrupt`.
> - `ai/AiPracticeViewModel` giữ cả buổi qua xoay màn hình: bắt đầu (gặp `409 AI_SESSION_ACTIVE` thì tự kết thúc buổi cũ rồi thử lại một lần), gửi lượt, nhận sự kiện, hẹn giờ 45 giây (quá hạn thì gửi ngắt để nói lại được).
> - `AiTurnTracker` (thuần, có test) khớp sự kiện theo `turnIndex`: lời đáp đến trước ACK vẫn nhận, câu cũ/lặp bị bỏ, thẻ sửa lỗi đến muộn vẫn gắn đúng lượt.
> - `AndroidTtsPlayer`: câu đầu của lượt thay hàng đợi, các câu sau nối thêm (`enqueue`); vòng sóng chỉ tắt khi câu cuối đọc xong (`UtteranceTracker`).
> - Màn nhận xét (`PracticeResultFragment`) tự hỏi lại `feedback` mỗi 1,5 giây khi `PENDING` (tối đa khoảng 1 phút); `INSUFFICIENT` (nói quá ít) và `FAILED` hiện một dòng giải thích; `levelUp` hiện hộp chúc mừng.
> - "Tiếp tục buổi trước" ở Trang chủ: buổi mới nhất có lượt nói (`ResumeCandidate`), ẩn thẻ nếu không có hoặc đã được tiếp tục.
> - Lịch sử (Hồ sơ → Lịch sử luyện tập → tab "Với AI"): `AiHistoryViewModel` + `AiHistoryRows` (nhóm theo ngày, thống kê buổi/phút/lượt), chạm một buổi mở `AiSessionDetailFragment`: từng lượt (câu mình nói, thẻ sửa lỗi, lời gia sư), nút Xem nhận xét, Tiếp tục buổi này, Xóa buổi (hỏi lại; buổi đang chạy không xóa được). Trường `correction` của lượt khai báo `JsonElement` vì server có thể gửi `"correction": null` (Gson ném lỗi nếu là `JsonObject`).
> - "AI nhớ gì về bạn" (Cài đặt → Quyền riêng tư): `AiMemoryFragment`, xem ghi chú (tiếng Anh), lỗi hay mắc, từ cần ôn, sở thích; nút Xóa bộ nhớ (hỏi lại). Đang tắt "Cho AI nhớ buổi trước" thì có dòng nhắc nhưng vẫn xóa được.
> - Khối "Kỹ năng so với tuần trước" (màn Tiến bộ): `SkillRows` từ `skills`: điểm tuần này và ▲/▼ thay đổi; thiếu một trong hai tuần thì ẩn phần thay đổi (không hiện 0).
> - Đã bỏ: bài kiểm tra trình độ ("Xếp trình độ"), AI giả (`FakeTutorEngine`), `PracticeStore`/`PracticeDraft*`, `HomeSampleData`.
> - Bản debug: giữ micro để mô phỏng một câu đã nhận dạng (không cần nói thật khi chạy máy ảo).

Màn hình: Luyện nói theo chủ đề, Chi tiết buổi luyện AI, Bài học buổi trước, Giọng gia sư AI.

| Bước | API / kênh dự kiến |
|---|---|
| Chọn kịch bản | **Đã nối:** `GET /api/ai/scenarios/recommended` (gợi ý theo mục tiêu và trình độ trong hồ sơ, ngang hoặc khó hơn trình độ, tối đa 10) và `GET /api/ai/scenarios?query=&level=` (tìm kiếm, chọn mức khó, kể cả dễ hơn trình độ). Mỗi chủ đề có `id`, `title`, `level`, `goals`, `setting`, `learnerGoal`, `estimatedMinutes`, `countsForLevel`; `countsForLevel = false` thì hiện nhãn "Không tính vào tiến độ lên trình độ". Danh mục nằm ở bảng `scenario` (migration V18, 36 chủ đề nháp), thay cho `HomeSampleData` |
| Bắt đầu buổi | **Đã nối:** `POST /api/ai/sessions {scenario, correctionMode?, mode?}` → 201 `{session, openingLine, suggestedPhrases, remainingToday}`. Xem "Vòng đời buổi luyện" bên dưới (409, 429, quy tắc). `mode`: `TURN` (mặc định); `HANDSFREE` chưa hỗ trợ (400 `MODE_NOT_SUPPORTED`) |
| Người dùng nói | **Đã nối:** `SpeechRecognizer` ra chữ → WS gửi `/app/ai/say {sessionId, text, sttConfidence, speakingSeconds, clientTurnId}`. **Gửi đủ `sttConfidence` (`EXTRA_CONFIDENCE_SCORES`) và `speakingSeconds`**, điểm phát âm và tốc độ nói lấy từ đó. Chi tiết và lỗi: `docs/websocket.md` mục 15 |
| AI trả lời | **Đã nối:** WS nhận `/user/queue/ai`: `ACK` (đã nhận lượt, kèm `turnIndex`), `REPLY_SENTENCE` (từng câu), `REPLY_END` (toàn văn), `ERROR` (`AI_UNAVAILABLE`). `CORRECTION` (sửa lỗi, chỉ khi chọn `correctionMode = IMMEDIATE` và AI đủ chắc: hiện câu đã sửa và giải thích cạnh bong bóng của lượt đó), `HINT`, `INTERRUPTED`, `LIMIT_REACHED` (60 lượt hoặc 45 phút: cho kết thúc buổi và xem nhận xét). Mỗi buổi một lượt chờ AI: khóa nút nói tới khi nhận `REPLY_END` hoặc `ERROR` (không thì `TURN_PENDING`). **Lời đáp đến theo luồng** (câu đầu tới ngay khi mô hình viết xong, các câu sau tiếp tục về): hiện phụ đề và đưa vào hàng đợi `TextToSpeech` từng câu một. Hết lời đáp mới có `REPLY_END`. Lời đáp có thể dở dang nếu mô hình đứt giữa chừng (xem `docs/websocket.md` mục 15) |
| Ngắt lời, gợi ý | **Đã nối:** WS `/app/ai/interrupt {sessionId}` (nút Ngắt: dừng `tts.stop()` rồi gửi; nhận `INTERRUPTED`, nói tiếp ngay được), WS `/app/ai/hint {sessionId}` (nút "Tôi nên nói gì?"; nhận `HINT` với `suggestions` tối đa 3 mục `{text, noteVi}` và `source` = `AI` hoặc `SCENARIO`; mỗi buổi có tối đa 5 lần gợi ý bằng AI, các lần sau và khi AI lỗi thì là mẫu câu của kịch bản; **mất vài giây khi `AI`**: hiện vòng chờ tới khi nhận `HINT`; `noteVi` có thể vắng). Chi tiết: `docs/websocket.md` mục 15 |
| Kết thúc | **Đã nối:** `POST /api/ai/sessions/{id}/end` → buổi `ENDED` (kèm `turnCount`, `speakingSeconds`); cộng thời gian nói vào mục tiêu hôm nay; gọi lặp lại an toàn (không cộng hai lần). Sau đó hỏi `GET /api/ai/sessions/{id}/feedback` |
| Tiếp tục buổi cũ | **Đã nối:** `POST /api/ai/sessions/{id}/resume` (nút "Tiếp tục" ở màn xem lại một buổi; body tùy chọn `{correctionMode}`) → 201 giống bắt đầu buổi (`session`, `openingLine`, `suggestedPhrases`, `remainingToday`), `session.resumedFromId` = mã buổi cũ. Xem "Tiếp tục buổi cũ" bên dưới |
| Bản nhận xét | **Đã nối:** `GET /api/ai/sessions/{id}/feedback`. Xem "Bản nhận xét cuối buổi" bên dưới |
| Bộ nhớ gia sư | **Đã nối:** `GET /api/ai/memory` → `{enabled, summary, frequentErrors, vocabToReview, interests, updatedAt}` (màn "AI nhớ gì về bạn" trong Quyền riêng tư; `summary` là ghi chú **tiếng Anh** của gia sư; chưa có thì `summary` và `updatedAt` là `null`, danh sách rỗng; `enabled` là cài đặt `aiMemoryEnabled`). `DELETE /api/ai/memory` → 204 (nút "Xóa bộ nhớ", gọi lặp lại an toàn). Bộ nhớ cập nhật SAU mỗi buổi có điểm vài giây đến vài chục giây (việc nền). Tắt `aiMemoryEnabled` thì gia sư không dùng và không cập nhật bộ nhớ (dữ liệu cũ vẫn còn tới khi xóa) |
| Lịch sử, xem lại, xóa | **Đã nối:** `GET /api/ai/sessions?limit=&before=` (mới nhất trước), `GET /api/ai/sessions/{id}` (kèm các lượt hội thoại), `DELETE /api/ai/sessions/{id}` (204). Nối lại buổi: chưa có |

**Vòng đời buổi luyện** (backend, bước 3; chưa có hội thoại thời gian thực nên chưa thử được cả buổi trên app):

| Tình huống | Phản hồi | App nên làm |
|---|---|---|
| Đã có buổi đang chạy | `409 AI_SESSION_ACTIVE` | Lấy `GET /api/ai/sessions` (buổi `ACTIVE` luôn ở đầu) rồi cho kết thúc hoặc vào lại |
| Đang chờ ghép, nói với người lạ hoặc gọi bạn | `409 USER_BUSY` | Báo bận |
| Hết số buổi hôm nay (mặc định 20, tính theo giờ Việt Nam, đếm theo buổi) | `429 AI_QUOTA_EXCEEDED` | Báo "mai luyện tiếp"; `remainingToday` ở kết quả bắt đầu cho biết còn mấy buổi |
| Chủ đề không có hoặc đã bị admin ẩn | `404 SCENARIO_NOT_FOUND` | Tải lại danh sách chủ đề |
| `HANDSFREE` | `400 MODE_NOT_SUPPORTED` | Chưa hiện lựa chọn này |
| Kết thúc buổi đã tự đóng | `409 SESSION_ABANDONED` | Xem như buổi đã xong |
| Xóa buổi đang chạy | `409 SESSION_ACTIVE` | Bắt kết thúc trước |

- Khi đang luyện AI: `POST /api/match/join` trả `409 AI_SESSION_ACTIVE`, bấm gọi bạn trả `409 ALREADY_IN_CALL`, và bạn bè gọi tới được ghi là bận.
- Buổi không có lượt nói nào quá **30 phút** được server tự đóng (`ABANDONED`); tài khoản bị khóa cũng đóng buổi đang chạy.
- Xóa buổi là xóa mềm: biến mất khỏi lịch sử, nội dung hội thoại bị xóa, nhưng buổi vẫn được tính vào số phút, tiến độ và hạn mức ngày.
- `session.countsForLevel` tính theo trình độ **lúc bắt đầu** buổi.

**Bản nhận xét cuối buổi** (`GET /api/ai/sessions/{id}/feedback`, backend bước 4):

- Gọi ngay sau `POST .../end` rồi **hỏi lại mỗi 1 đến 2 giây khi `status = PENDING`** (thường vài giây; ngừng hỏi sau khoảng 30 giây và hiện "đang chấm, xem lại sau").
- `status`: `OK` (có điểm), `INSUFFICIENT` (chưa đủ dữ liệu: dưới 3 lượt nói, hoặc dưới 40 từ và dưới 60 giây nói; hiện "chưa đủ dữ liệu để chấm", không có điểm), `FAILED` (chưa chấm được, không có điểm, nút "Thử lại" không có: chỉ báo lỗi).
- Khi `OK`: `scoreTotal` (0-100), `label` (`Xuất sắc` từ 90, `Rất tốt` 80-89, `Tốt` 65-79, `Khá` 50-64, `Cần cố gắng` dưới 50) và bốn điểm thành phần `scoreGrammar` (35%), `scoreVocab` (25%), `scoreFluency` (25%), `scorePronunciation` (15%). **Phát âm chỉ là ước lượng**: ghi rõ "ước lượng" cạnh điểm. Điểm thành phần có thể là `null` (thiếu dữ liệu): ẩn dòng đó.
- Hiện thêm `wpm` (từ/phút), `errors` (`original` → `corrected`, giải thích `explanationVi`), `vocabCommentVi` (nhận xét ngắn về từ vựng; rỗng/`null` thì ẩn), `newWords` (mỗi mục là đối tượng `{word, meaningVi, example}`, tối đa 5; `meaningVi` hoặc `example` có thể rỗng thì ẩn dòng đó), `strengths` (mảng chuỗi), `recurringErrors` (mỗi mục `{type, example, tipVi}`, tối đa 3: "lỗi bạn hay lặp lại"), `suggestion`, và `deltaVsPrevious` ("+4 so với buổi trước"; `null` thì ẩn). Mọi danh sách có thể rỗng.
- `INSUFFICIENT` còn xảy ra khi AI cho rằng buổi quá ít nội dung để chấm từ vựng: khi đó không có điểm nhưng `suggestion` và `vocabCommentVi` vẫn có, hãy hiện (ví dụ "Lần sau hãy nói nhiều hơn nhé").
- Điểm do server tính bằng công thức cố định, **app không gửi điểm**. App chỉ cần gửi đúng hai số đo cho mỗi lượt nói qua WebSocket sau này: `sttConfidence` (0..1, từ `EXTRA_CONFIDENCE_SCORES` của `SpeechRecognizer`) và `speakingSeconds` (thời gian người dùng nói thật). Thiếu thì điểm phát âm và tốc độ nói bị bỏ khỏi điểm tổng, không bị tính 0.
- **`levelUp`:** có (`{fromLevel, toLevel}`) khi chính buổi này làm người dùng được **tự nâng trình độ**: hiện popup chúc mừng "B1 → B2" rồi cập nhật trình độ trong app (đổi trình độ ảnh hưởng ghép cặp và độ khó AI từ lượt sau). `null` thì không có popup. Xem lại nhận xét sau này vẫn thấy `levelUp`.
- Lỗi: `409 SESSION_ACTIVE` (chưa kết thúc), `409 SESSION_ABANDONED` (buổi tự đóng, không có nhận xét), `404 SESSION_NOT_FOUND`.

**Tiếp tục buổi cũ** (`POST /api/ai/sessions/{id}/resume`):

- Server tạo một buổi **MỚI** (`ACTIVE`) cùng chủ đề; gia sư **nhớ ngữ cảnh** vì các lượt cuối của buổi cũ (tối đa 10 lượt) được đưa vào lịch sử hội thoại. Buổi cũ **không đổi** (đã chấm điểm, đã cộng phút); buổi mới có điểm, nhận xét và phút luyện **riêng** (chỉ tính phần nói ở buổi mới), và **trừ hạn mức** như một buổi mới (`remainingToday`).
- `openingLine` = "Welcome back! Let's pick up where we left off." nối với **câu cuối gia sư đã nói** ở buổi cũ (nếu lượt cuối có lời đáp). Đọc to câu này bằng `TextToSpeech` rồi để người học nói tiếp như buổi bình thường (WS `/app/ai/say`, `/app/ai/hint`...): gợi ý và thẻ sửa lỗi của lượt đầu hiểu đúng câu này.
- `correctionMode` giữ của buổi cũ; gửi `{"correctionMode":"IMMEDIATE"}` hoặc `"END"` để đổi. Sai giá trị: 400.
- Điều kiện: buổi cũ là của mình, chưa xóa, `ENDED` hoặc `ABANDONED` (bị tự đóng vì bỏ quên cũng tiếp tục được), có ít nhất một lượt nói. Mỗi buổi chỉ tiếp tục được **một lần**: muốn nối tiếp nữa thì tiếp tục buổi **mới nhất** (nối thành chuỗi). Buổi nối đã xóa thì tiếp tục lại buổi cũ được.
- Lỗi: `404 SESSION_NOT_FOUND` (không có, không phải của bạn, hoặc đã xóa), `404 SCENARIO_NOT_FOUND` (chủ đề đã bị ẩn), `409 AI_SESSION_ACTIVE` (đang có buổi chạy: kết thúc trước), `409 USER_BUSY`, `409 NOTHING_TO_RESUME` (buổi cũ không có lượt nói nào: hãy bắt đầu buổi mới), `409 ALREADY_RESUMED` (buổi này đã được tiếp tục bằng buổi khác: tiếp tục buổi mới nhất), `429 AI_QUOTA_EXCEEDED`. Gợi ý cho màn hình: chỉ hiện nút "Tiếp tục" ở buổi chưa được nối (`resumedFromId` của buổi khác trỏ tới nó thì ẩn); `GET /api/ai/sessions` và chi tiết có `resumedFromId` để vẽ "buổi này tiếp nối buổi nào".

**Tự nâng trình độ** (server làm, app không gọi API nào): sau mỗi buổi AI vừa có điểm, nếu đủ **cả ba điều kiện** (tối thiểu 450 phút cho B1 lên B2: A2 150, B1 300, B2 450, C1 600, C2 800 phút; chuỗi 7 ngày đạt mục tiêu; điểm trung bình 10 buổi AI gần nhất có điểm và `countsForLevel` từ 80) **và** đã cách lần đổi trình độ gần nhất ít nhất **14 ngày**, thì nâng đúng **một** mức. Sau khi nâng, mọi điều kiện tính lại từ đầu. Người dùng không tự đổi và không bị hạ. Khi nâng: có dòng `AUTO` trong `GET /api/users/me/level-history`, có thông báo `LEVEL_UP` (mục 6.9), thiết bị tắt app nhận thông báo đẩy `type = LEVEL_UP` (kèm `fromLevel`, `toLevel`), và bản nhận xét của buổi vừa rồi có `levelUp`. Chỉ đánh giá sau buổi AI có điểm: phút và chuỗi ngày đạt sau cùng nhờ cuộc gọi với người sẽ được xét ở buổi AI kế tiếp.

Luồng đề xuất cho màn hình:
1. Xin quyền `RECORD_AUDIO`. Khởi tạo `SpeechRecognizer` và `TextToSpeech` (đặt `setSpeechRate(aiSpeed)`).
2. `SpeechRecognizer` trả **kết quả cuối** → gửi `/app/ai/say` (hiện chữ người dùng ngay).
3. Nhận `REPLY_SENTENCE` từng câu → hiển thị phụ đề dần (nếu `aiShowSubtitle`) và **đưa câu vào hàng đợi `TextToSpeech`** (`QUEUE_ADD`), không đọc đè.
4. Nhận `CORRECTION` → hiển thị gợi ý sửa lỗi cạnh câu của người dùng.
5. Người dùng nói chen: dừng TTS (`tts.stop()`), xóa hàng đợi, gửi tín hiệu ngắt.
6. `LIMIT_REACHED` → hiện hết lượt/hết thời gian, không gửi nữa.
`SpeechRecognizer` và `TextToSpeech` **hoạt động trên máy**, đừng chờ backend để làm và thử. Có thể dựng màn hình bằng "AI giả" trả lời cố định.

### 7.5 Gọi video từ khung chat và cuộc gọi đến (Module 5c) ✅
Backend đã làm: **xem mục 6.8** (API, sự kiện WebSocket, thông báo đẩy, quy tắc). Bảng dưới là phác thảo ban đầu, giữ lại phần "việc chỉ phía app làm được".

| Bước | API / kênh dự kiến |
|---|---|
| Bấm gọi | `POST /api/conversations/{id}/call` → có `callId` |
| Máy được gọi, **app đang mở** | WS `/user/queue/call` `INVITE` → hiện màn cuộc gọi đến |
| Máy được gọi, **app đã tắt** | **Thông báo đẩy FCM ưu tiên cao**, loại `CALL_INVITE` → hiện màn cuộc gọi đến |
| Trả lời | `POST /api/calls/{id}/accept` hoặc `reject`; bên gọi hủy thì nhận `CANCELLED` |
| Kết thúc | `POST /api/calls/{id}/end` |
| Trạng thái | WS `/user/queue/call`: `INVITE`, `ACCEPTED`, `REJECTED`, `CANCELLED`, `EXPIRED`, `BUSY`, `ENDED` |

Việc **chỉ phía app** (đã làm: màn cuộc gọi đến lúc khóa máy, Foreground Service, chuông; **chưa làm**: bong bóng nổi):
- **Màn cuộc gọi đến lúc khóa máy / app tắt:** thông báo `fullScreenIntent` + `IMPORTANCE_HIGH` kênh riêng; `FirebaseMessagingService.onMessageReceived` chạy cả khi app đã tắt (nhận loại *data message*, **không dùng *notification message***, vì loại đó không chạy code của bạn khi app nền).
- **Giữ cuộc gọi khi người dùng ra màn hình chính:** Foreground Service (loại microphone/camera), có thông báo cố định.
- **Bong bóng nổi khi đang gọi mà ra khỏi app:** cần quyền vẽ đè (`SYSTEM_ALERT_WINDOW`) hoặc API Bubbles; bắt đầu bằng thông báo trong foreground service, cân nhắc thêm bong bóng sau.
- **Chuông:** `RingtoneManager` hoặc nhạc riêng, dừng khi trả lời/từ chối/hết hạn.
- Android 13+ phải xin `POST_NOTIFICATIONS`; Android 14+ có thể phải người dùng cấp quyền toàn màn hình cho `USE_FULL_SCREEN_INTENT`: **kiểm tra chính sách Google Play lúc làm** vì quy định này đang thay đổi.

### 7.6 Tiến bộ, lịch sử, thông báo, góp ý (Module 6) ✅
| Màn hình | API / kênh |
|---|---|
| Lịch sử luyện tập (người) | ✅ `GET /api/history/matches`, xem mục 6.11. Lịch sử luyện với AI chờ gia sư AI |
| Tiến bộ (Tuần/Tháng/Tất cả), Chuỗi ngày luyện | ✅ `GET /api/progress`, `GET /api/users/me/level-history`, xem mục 6.11. Khối "kỹ năng so với tuần trước" lấy từ `skills` (backend đã có; app còn hiện "sắp có", nối khi app nối gia sư AI) |
| Thông báo | ✅ đã làm, xem mục 6.9 (`GET /api/notifications`, `PUT .../read`, `PUT .../read-all`) và mục 6.8 (đăng ký mã FCM) |
| Nhắc luyện tập, hẹn lịch luyện | ✅ **Trên máy**: báo thức `AlarmManager` theo `Settings.reminder*` (mục 10.3) |
| Báo lỗi, Gửi góp ý | ✅ `POST /api/feedback` và `POST /api/feedback/{id}/screenshot` (ảnh chụp màn hình), xem mục 6.11 |
| Báo cáo người dùng | ✅ `POST /api/reports`, xem mục 6.10 |
| Điều khoản | Màn hình tĩnh (nội dung trong app hoặc liên kết web) |

### 7.7 Web admin (Module 7) ⚪
Ứng dụng web React riêng (`admin-web/`, xem [admin-web.md](admin-web.md)), **không thuộc app Android**.

---

## 8. Offline với Room

> **App hiện chưa dùng Room**: các màn tải lại từ server khi mở. Phần dưới là hướng làm nếu sau này cần chạy offline.

Nguyên tắc: **Room là nguồn dữ liệu duy nhất cho giao diện.** Màn hình chỉ quan sát Room (`LiveData<List<...>>`); mạng chỉ làm một việc là ghi vào Room. Nhờ vậy mở app là có ngay dữ liệu cũ, mất mạng vẫn xem được.

| Bảng Room | Nội dung | Làm mới khi |
|---|---|---|
| `me` | hồ sơ + cài đặt | mở app, mở màn hồ sơ/cài đặt |
| `conversation` | danh sách chat, tin cuối, chưa đọc, `friendStatus`, `blockStatus` | `GET /api/conversations`, và mỗi sự kiện `MESSAGE`/`ACK`/`READ` |
| `message` | `id` (có thể `null` khi còn `SENDING`), `clientMsgId`, `conversationId`, `senderId`, `content`, `createdAt`, `readAt`, **`state`** (`SENDING`, `SENT`, `FAILED`) | gửi, nhận, lấy bù, cuộn lên |

Quy tắc:
- Khóa loại trùng: `(conversationId, clientMsgId)` và `id` khi có.
- Sắp xếp màn chat theo `id` (tin còn `SENDING` đặt cuối, sắp theo thời điểm tạo cục bộ).
- Hàng đợi gửi (outbox) = các dòng `state = SENDING`; gửi lại lúc nối WebSocket, mỗi tin tối đa vài lần, quá thì `FAILED` để người dùng bấm gửi lại.
- Đăng xuất: **xóa toàn bộ Room** (dữ liệu thuộc người dùng cũ).
- Không cần chỗ lưu cho API 🚧 cho tới khi chúng có.

---

## 9. Làm giao diện khi backend chưa xong

Với mọi chức năng 🚧, đặt một **giao diện Java (Repository)** giữa ViewModel và nguồn dữ liệu, rồi có hai bản cài đặt:

```java
public interface FriendRepository {
    void sendRequest(long userId, Callback<Void> cb);
    LiveData<List<FriendRequest>> incoming();
}
public class FakeFriendRepository implements FriendRepository { /* dữ liệu cứng, trễ giả 500 ms */ }
public class RemoteFriendRepository implements FriendRepository { /* gọi Retrofit, viết sau khi backend xong */ }
```
Chọn bản nào bằng `BuildConfig` hoặc một cờ trong `ServiceLocator`. Khi backend xong chỉ phải viết `Remote...`, **không phải sửa giao diện/ViewModel**.

Cách khác cho API REST: `MockWebServer` (hoặc một server giả nhỏ) trả JSON mẫu theo đặc tả. Dùng khi muốn kiểm tra cả lớp Retrofit.

Chức năng làm **độc lập hoàn toàn** (không cần backend) còn lại: dịch ML Kit, nhận diện giọng nói và TTS cho gia sư AI.

---

## 10. Việc đặc biệt của từng nền tảng

### 10.1 Chạy nền và thông báo
- Android 13+ phải xin `POST_NOTIFICATIONS` lúc chạy; xin ở thời điểm hợp lý (sau đăng ký, hoặc khi bật nhắc luyện tập), không xin ngay lúc mở app. Kiểm tra quyền bằng `core/NotificationPermission.isGranted(context)`: Android 8 đến 12 không có quyền này nên `checkSelfPermission(POST_NOTIFICATIONS)` luôn báo từ chối (lỗi này từng làm mất mọi thông báo trên các máy đó).
- Tạo kênh thông báo riêng: *Tin nhắn*, *Cuộc gọi đến* (ưu tiên cao, chuông), *Nhắc luyện tập*.
- Nhận thông báo đẩy khi app tắt: dùng *data message* và tự dựng thông báo trong `FirebaseMessagingService` (cần cho cuộc gọi đến và để cập nhật Room).

### 10.2 FCM ✅ (backend đã làm, xem mục 6.8)

> **Đã làm sẵn trong app (gói `push/`):** `PairUpMessagingService` nhận tin dữ liệu, `PushMessage` đọc tin, `PushNotifier` dựng thông báo (ba kênh: Tin nhắn, Kết bạn, Cuộc gọi đến; tin nhắn gộp một thông báo mỗi cuộc trò chuyện), `PushTokens` đăng ký/gỡ mã thiết bị. Mã được đăng ký mỗi lần mở `MainActivity` và trong `onNewToken`, gỡ TRƯỚC khi đăng xuất. Chạm vào thông báo mở đúng đoạn chat (`MainActivity.EXTRA_OPEN_CHAT`).
>
> **Cần `android/app/google-services.json` (KHÔNG commit, đã nằm trong `.gitignore`):** xin bạn backend (dự án Firebase `pairup-d46bb`, gói `com.example.pairup`) rồi đặt vào `android/app/`. Không có file thì app vẫn build và chạy bình thường, chỉ không nhận thông báo đẩy. Muốn thử đẩy thật cần emulator có Google Play (ví dụ ảnh `google_apis_playstore`) hoặc máy thật, và backend chạy với `PUSH_MODE=fcm` + `FIREBASE_CREDENTIALS_FILE`.
>
> **Cuộc gọi đến** lúc khóa máy dùng `setFullScreenIntent` mở thẳng màn trả lời. **Chưa thử thật:** máy ảo không đăng nhập Google nên Firebase trả `UNREGISTERED` và server xóa mã; cần điện thoại thật hoặc máy ảo đã đăng nhập tài khoản Google.
1. Tạo dự án Firebase, thêm `google-services.json` vào app (không commit khóa riêng của server).
2. Lấy token: `FirebaseMessaging.getInstance().getToken()`; gửi lên server bằng `POST /api/notifications/register-token` sau mỗi lần đăng nhập, mỗi lần mở app và khi `onNewToken` chạy.
3. Đăng xuất: gọi `POST /api/notifications/unregister-token` **trước** khi đăng xuất để không nhận thông báo của tài khoản cũ.
4. Server gửi *data message* (không có phần hiển thị sẵn, app tự dựng thông báo) trong `onMessageReceived`. Các loại, theo trường `type`:

| `type` | Khi nào | Trường dữ liệu (tất cả là chuỗi) | App làm gì |
|---|---|---|---|
| `CALL_INVITE` | Có người gọi video (ưu tiên cao) | `callId`, `conversationId`, `callerId`, `callerName`, `callerAvatar`, `expiresAt` | Dựng màn cuộc gọi đến (mục 6.8) |
| `CALL_CANCEL` | Người gọi hủy, hết 60 giây, hoặc người nhận đã nhận / từ chối trên máy khác (máy vừa bấm cũng nhận, vô hại) | `callId` | Tắt chuông và màn cuộc gọi đến (chỉ gỡ thông báo, không hủy cuộc gọi đang diễn ra) |
| `MESSAGE` | Có tin nhắn mới, **chỉ khi bạn không có kết nối WebSocket** | `conversationId`, `messageId`, `senderId`, `senderName`, `senderAvatar` (rỗng nếu không có ảnh), `messageType` (`TEXT` hoặc `IMAGE`), `preview` (đoạn đầu tin, tối đa 100 ký tự; tin ảnh là "Đã gửi một ảnh"), `unreadCount` (số tin chưa đọc của cuộc trò chuyện này) | Hiện **MỘT** thông báo cho mỗi `conversationId` (dùng `conversationId` làm id thông báo, các tin sau **cập nhật** nó): `senderName` + `preview`, hoặc "`senderName`: `unreadCount` tin nhắn mới" khi `unreadCount` > 1. Bấm vào mở đúng cuộc trò chuyện |
| `FRIEND_REQUEST` | Có người gửi lời mời kết bạn | `conversationId`, `userId`, `userName`, `userAvatar` | "`userName` muốn kết bạn với bạn"; bấm vào mở chat, có nút Chấp nhận / Từ chối (mục 6.7) |
| `FRIEND_ACCEPTED` | Lời mời của bạn được chấp nhận | `conversationId`, `userId`, `userName`, `userAvatar` | "`userName` đã chấp nhận lời mời kết bạn"; bấm vào mở chat |
| `LEVEL_UP` | Được tự nâng trình độ (ưu tiên thường, hết hạn sau 7 ngày) | `fromLevel`, `toLevel` | "Chúc mừng! Bạn đã lên trình độ `toLevel`"; bấm vào mở màn Tiến bộ |

**Quy tắc:**
- Tin nhắn **không** có trong màn Thông báo (chỉ đẩy FCM); lời mời và được chấp nhận kết bạn thì có cả hai (mục 6.9).
- Server chỉ đẩy khi **không có kết nối WebSocket** của bạn: app đang mở đã nhận qua WebSocket, đừng tự hiện thêm. Vì vậy hãy đóng WebSocket khi app vào nền (mục 6.2), không thì sẽ không nhận được FCM.
- `pushEnabled = false` (mục 5.3) tắt `MESSAGE`, `FRIEND_REQUEST`, `FRIEND_ACCEPTED`, `LEVEL_UP`; **cuộc gọi đến vẫn đến**.
- Tin cùng cuộc trò chuyện chưa kịp giao thì FCM chỉ giữ tin mới nhất (khóa gộp), nên máy tắt lâu mở lên không nhận một loạt: nhớ lấy `unreadCount` từ tin cuối thay vì tự đếm số thông báo nhận được. Tin thiếu thì lấy bù qua `GET /api/conversations/{id}/messages?after=...` (mục 6.5).
- Thông báo trong danh sách (mục 6.9) được server tự dọn sau 90 ngày.

### 10.3 Nhắc luyện tập và hẹn lịch luyện ✅ (đã làm)
Gói `core/reminder/`: `ReminderPlan` tính giờ báo kế tiếp (thuần, có test; `reminderDays` bit0 = Thứ 2 … bit6 = Chủ nhật), `ReminderScheduler` đặt **báo thức đúng giờ** bằng `AlarmManager` (quyền `USE_EXACT_ALARM`; Android 12 trở xuống dùng `SCHEDULE_EXACT_ALARM`), `ReminderReceiver` hiện thông báo và đặt lại lịch sau khi khởi động máy hoặc cập nhật app. Lịch được đặt lại khi mở app và khi cài đặt đổi (`data/SettingsSync`), bị xóa khi đăng xuất. Hẹn lịch luyện với bạn trong đoạn chat (`chat/SchedulePracticeFragment`): app gửi một **thẻ lịch hẹn** vào đoạn chat (tin chữ có tiền tố `[[pairup:appointment:v1]]<giờ>`, hủy là `[[pairup:appointment-cancel:v1]]<giờ>`, xem `chat/ChatAppointment`), server chỉ lưu như tin thường nên **người kia cũng thấy thẻ**; còn **chuông nhắc** (nếu bật "Nhắc tôi trước 10 phút") là báo thức **chỉ trên máy người đặt**. Thẻ do **người kia** gửi có nút **"Nhắc tôi"** (bấm để máy này cũng đặt báo thức trước giờ hẹn 10 phút, thẻ đổi thành "Đã bật nhắc", bấm lại thì gỡ; ẩn khi lịch đã hủy hoặc giờ hẹn đã qua); người kia hủy lịch thì nhắc đã đặt trên máy này tự bị gỡ. Báo thức do `AlarmManager` đặt nên vẫn đổ chuông khi đã đóng app. Cố ý KHÔNG có API lịch hẹn riêng ở server: ai không bấm "Nhắc tôi" thì không được nhắc (như Messenger); chỉ làm thêm nếu sau này cần thông báo đẩy thay người chưa đặt nhắc. Người dùng chưa cho phép thông báo thì không hiện gì.

### 10.4 Giữ ổn định
- Xoay màn hình/đổi cấu hình: dữ liệu ở ViewModel/Room, đừng gọi lại API khi xoay.
- Mọi `Callback` có thể về sau khi màn hình đã đóng: gắn vào `ViewModel` (LiveData), không giữ `Activity`/`Fragment` trong callback.
- Không bao giờ làm việc nặng (giải mã ảnh, JSON lớn) trên luồng chính.

---

## 11. Câu hỏi cả nhóm cần chốt (ảnh hưởng tới app)

1. ~~SDK gọi video/thoại~~ **Đã chốt:** Agora (mục 6.8).
2. ~~Firebase~~ **Đã chốt:** dự án `pairup-d46bb`. Khóa của server và `google-services.json` do bạn backend giữ, đưa riêng, không commit.
3. **Tên miền + HTTPS** cho bản chạy thật (Android chặn HTTP thường và `ws://` ngoài bản debug): **chưa có**, làm cùng lúc triển khai VPS.
4. ~~`minSdk`~~ **Đã chốt:** 26 (dùng được `java.time`, không cần desugaring).
5. **Còn mở:** Module 8 (công cụ đánh giá), "Kỹ năng trung bình" ở màn Hồ sơ (chưa có API). Gia sư AI đã nối ngày 18/11/2026. Dịch ML Kit (Module 3) đã làm ngày 15/11/2026. Gửi ảnh, sửa, thu hồi tin đã nối ngày 11/11/2026.

---

## 12. Thứ tự làm đề xuất cho app

1. **Đã xong:** dựng dự án, Module 1, tin nhắn, kết bạn, gọi video, thông báo và FCM, Tiến bộ, lịch sử, góp ý, nhắc luyện tập.
2. ~~Gia sư AI~~ **Đã nối** ngày 18/11/2026 (mục 7.4). Lịch sử buổi AI, "AI nhớ gì về bạn", khối kỹ năng ở màn Tiến bộ đã nối cùng ngày.
3. ~~Nối ghép cặp từ nút "+"~~ **Đã nối** ngày 15/11/2026 (mục 6.10); còn thử hai điện thoại thật.
4. ~~Dịch tin nhắn bằng ML Kit~~ **Đã làm** ngày 15/11/2026 (mục 7.3).
5. Trước khi phát hành: thử thông báo đẩy và gọi video trên hai điện thoại thật; đổi địa chỉ server sang HTTPS.
6. Xong phần nào: đối chiếu Swagger và cập nhật bảng ở mục 1.1 của tài liệu này.

> Hỏi gì không rõ: xem Swagger trước, rồi `docs/websocket.md`, rồi đặc tả `PairUp-v2-DacTa-Module.md`; mâu thuẫn thì code backend + Swagger là đúng.
