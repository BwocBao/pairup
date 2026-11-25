# Web admin PairUp

Ứng dụng React riêng (`admin-web/`) để quản trị: xem số liệu, quản lý người dùng, xử lý báo cáo, xem phiên, nhật ký thao tác, góp ý và quản lý chủ đề ghép cặp. Gọi backend qua REST `/api/admin/**` (Swagger, nhóm **"9. Quản trị (admin)"**). Không thuộc app Android.

## Chạy

**Bằng Docker (cùng bộ với backend):**

```bash
docker compose -f deploy/docker-compose.yml up -d --build
```

Mở `http://localhost:8081`, đăng nhập `admin@pairup.test` / `Admin1234`. Hai giá trị này **công khai, chỉ để thử trên máy bạn** (đặt `ADMIN_EMAIL`, `ADMIN_PASSWORD` trong `deploy/.env` để đổi). Nginx trong container phục vụ web và chuyển tiếp `/api` tới backend nên web và API cùng một địa chỉ.

**Khi đang sửa web (chạy nóng):** backend chạy sẵn ở `http://localhost:8080` (Docker hoặc IDE), rồi:

```bash
cd admin-web
cp .env.example .env.development.local
npm install
npm run dev
```

Mở `http://localhost:5173`. Web gọi thẳng `http://localhost:8080` (`VITE_API_BASE`); backend đã cho phép địa chỉ `http://localhost:5173` (`ADMIN_ALLOWED_ORIGINS`).

```bash
npm test          # kiểm thử (vitest)
npm run build     # kiểm tra kiểu và dựng bản chạy thật vào dist/
```

## Các trang

| Trang | Làm gì | API |
|---|---|---|
| Tổng quan | Số liệu tức thời (tự làm mới 30 giây), biểu đồ theo ngày, chất lượng ghép cặp (kèm thời gian chờ ghép và tỉ lệ hủy tìm), **ghép cặp theo giờ trong ngày** (tỉ lệ tìm được bạn và thời gian chờ trung bình của từng giờ 0 đến 23), an toàn (báo cáo theo lý do, **báo cáo theo ngày**, khóa tài khoản theo ngày) và **chấm điểm độc hại tự động** (số báo cáo đã chấm, tỉ lệ báo cáo và tỉ lệ tin bị chấm độc hại, số báo cáo chấm lỗi) | `/metrics/overview`, `/daily`, `/matching`, `/safety` |
| Gia sư AI | Theo dõi gia sư AI theo 7, 14 hoặc 30 ngày: lời đáp (thành công, hỏng, bị ngắt, **tỉ lệ lỗi** tô màu theo mức), **độ trễ** và **TTFT** (trung bình, p50, p95), token và tốc độ sinh; buổi luyện (đang chạy, kết thúc, bỏ quên, tiếp tục, số người học); việc trả JSON (kiểm lỗi, nhận xét cuối buổi: hỏng và tỉ lệ); **gợi ý và bộ nhớ gia sư** (số lượt gọi mô hình, sai định dạng và lỗi, số lần xin gợi ý khi đã hết lượt dùng AI, độ trễ; lấy từ nhật ký gọi mô hình `ai_call_log`); **mô hình** đang trả lời (mô hình dự phòng hiện riêng) và **phiên bản lời dặn**; **hạn mức hôm nay** (số buổi, người đã hết hạn mức, lượt gọi mô hình so với ngân sách ngày, dòng từ 80% được tô cảnh báo) | `/metrics/ai` |
| Hệ thống | Sức khỏe máy chủ backend (tự làm mới 15 giây): thời gian chạy, bộ nhớ, CPU, luồng, PostgreSQL, Redis, WebSocket, yêu cầu HTTP; **hàng đợi việc nền** (số việc đang chờ và số việc ở hàng thư chết của từng hàng đợi RabbitMQ) | `/metrics/system` |
| Người dùng | Tìm theo email, tên hoặc mã; lọc theo trạng thái, vai trò; tải thêm | `GET /users` |
| Chi tiết người dùng | Hồ sơ, số liệu, thiết bị (trình duyệt, IP), phiên gần đây, **khóa và mở khóa** | `GET /users/{id}`, `POST /users/{id}/ban`, `/unban`, `GET /sessions?userId=` |
| Báo cáo | Hàng chờ ưu tiên: người bị **nhiều người khác nhau** báo cáo nhất lên đầu, rồi điểm AI; cột Điểm AI hiện "Chấm lỗi" hoặc "Đang chấm" khi chưa có điểm; nút **Chấm lại báo cáo lỗi** (chấm lại mọi báo cáo chấm lỗi và dọn hàng thư chết) | `GET /reports`, `POST /reports/retriage-failed` |
| Chi tiết báo cáo | Đọc đoạn chat đến lúc báo cáo (có tin ảnh, tin đã sửa kèm **bản gốc**, tin đã thu hồi), **xác nhận vi phạm** (tùy chọn khóa luôn) hoặc **bỏ qua**; khối Gợi ý của AI có nút **Chấm lại** khi báo cáo chấm lỗi hoặc chưa được chấm (đang chấm thì tự tải lại ba giây một lần) | `GET /reports/{id}`, `POST /reports/{id}/resolve`, `/ignore`, `/retriage` |
| Phiên | Buổi ghép cặp và cuộc gọi bạn bè, mới nhất trước | `GET /sessions` |
| Nhật ký | Mọi thao tác của admin (ai, làm gì, đối tượng, lý do, IP) | `GET /logs` |
| Góp ý | Góp ý và báo lỗi từ app, lọc theo loại và khu vực; có liên kết xem ảnh chụp màn hình nếu người dùng đính kèm | `GET /feedback` |
| Chủ đề | Chủ đề muốn nói ở màn "Luyện với người": **thêm**, **đổi tên**, **ẩn và hiện lại**, **đổi thứ tự** (nút lên/xuống); mỗi chủ đề kèm số người đang chọn. Có hiệu lực ngay, app không cần cập nhật | `GET /topics`, `POST /topics`, `PUT /topics/{code}`, `POST /topics/{code}/move` |
| Kịch bản AI | Kịch bản luyện với gia sư AI: **thêm**, **sửa** (mọi trường trừ mã), **ẩn và hiện lại**; lọc theo từ khóa, mức khó, trạng thái. Nội dung admin **tự viết** (bản nháp do AI soạn sẽ thêm sau khi nối LLM). Có hiệu lực ngay ở app | `GET /scenarios`, `POST /scenarios`, `PUT /scenarios/{id}` |

## Bảo mật

- **Chỉ tài khoản có role ADMIN** đăng nhập được. Người dùng thường nhập đúng mật khẩu vẫn nhận cùng thông báo "sai email hoặc mật khẩu" như khi sai mật khẩu (không lộ email nào là admin). Mọi `/api/admin/**` yêu cầu role ADMIN (chưa đăng nhập 401, người dùng thường 403).
- **Access token chỉ nằm trong bộ nhớ** của trang (không localStorage, không sessionStorage). **Refresh token chỉ nằm trong cookie `HttpOnly`, `SameSite=Strict`, `Path=/api/admin/auth`**, JavaScript không đọc được. Tải lại trang thì web lấy lại phiên bằng cookie. Gặp 401 giữa chừng, web làm mới **một lần** (nhiều yêu cầu cùng lúc dùng chung một lần) rồi gọi lại; làm mới thất bại thì về trang đăng nhập.
- **CORS** chỉ cho phép đúng địa chỉ trong `ADMIN_ALLOWED_ORIGINS`, và chỉ với `/api/admin/**`.
- **Tài khoản admin tạo từ biến môi trường** lúc backend khởi động (`ADMIN_EMAIL`, `ADMIN_PASSWORD`), không nằm trong migration. Không tự nâng quyền một tài khoản thường đã tồn tại.
- Không khóa được tài khoản admin (`409 CANNOT_BAN_ADMIN`). Mỗi thao tác ghi một dòng nhật ký **cùng giao dịch** với chính thao tác.
- Admin chỉ đọc được tin nhắn của cuộc trò chuyện **đã bị báo cáo**, và chỉ đến lúc báo cáo. Tin đã **sửa** hiện cả bản mới và bản gốc (bản gốc chỉ admin thấy, người dùng thì không). Tin đã **thu hồi**: người gửi thu hồi **sau khi** người kia báo cáo thì nội dung và ảnh vẫn còn cho admin (người dùng không thấy); thu hồi **trước khi** bị báo cáo thì đã xóa thật, admin chỉ thấy dấu "đã thu hồi". Ảnh hiện ngay trong đoạn chat, bấm vào để mở ảnh gốc.
- Nginx đặt `X-Frame-Options: DENY`, `Content-Security-Policy` chặt, `Referrer-Policy: no-referrer`.

## Chủ đề ghép cặp do admin quản lý

Danh sách chủ đề nằm trong bảng `match_topic` (migration V17, nạp sẵn 10 chủ đề), không còn nằm trong code. App Android **không giữ danh sách cứng**: mỗi lần mở màn "Luyện với người" gọi `GET /api/topics` rồi tự vẽ nút theo đúng thứ tự và tên server trả về. Vì vậy admin thêm hoặc sửa trên trang **Chủ đề** thì người dùng thấy ở lần mở màn kế tiếp, không cần phát hành lại app.

Quy tắc:
- **Mã chủ đề** (ví dụ `TRAVEL`): chữ in hoa, số, dấu gạch dưới, bắt đầu bằng chữ cái, 2 đến 30 ký tự. **Không đổi được sau khi tạo** vì bộ lọc của người dùng, hàng đợi và các buổi ghép đều lưu theo mã. Chỉ đổi được tên.
- **Không có nút xóa.** Muốn bỏ một chủ đề thì **ẩn**: chủ đề biến khỏi app và không chọn thêm được (`400 VALIDATION_ERROR` nếu cố lưu), người đã chọn từ trước vẫn giữ mã trong bộ lọc (vô hại), các buổi cũ vẫn ghi mã đó. Cột "Số người chọn" giúp cân nhắc trước khi ẩn.
- Chủ đề mới nằm cuối danh sách; đổi thứ tự bằng nút ▲ ▼ (đổi chỗ với chủ đề liền kề, kể cả chủ đề đã ẩn).
- Mỗi thao tác ghi nhật ký (`CREATE_TOPIC`, `UPDATE_TOPIC`, `HIDE_TOPIC`, `SHOW_TOPIC`, `MOVE_TOPIC`), đối tượng loại `TOPIC`; đổi tên ghi cả tên cũ và tên mới trong cột lý do.
- Tên chủ đề của một buổi đang diễn ra (`session.topic` chỉ là mã) app tra từ danh sách đã tải lần gần nhất; chủ đề vừa bị ẩn thì phòng không hiện tên chủ đề.

## Khóa tài khoản làm gì (một giao dịch)

Đổi sang `BANNED` → thu hồi mọi phiên đăng nhập (access token đang cầm bị chặn ngay, đóng mọi kết nối WebSocket) → rút khỏi hàng đợi ghép cặp → kết thúc buổi ghép cặp đang diễn ra (lý do `BANNED`, người kia nhận `SESSION_ENDED`) → hủy hoặc kết thúc các cuộc gọi bạn bè đang đổ chuông hoặc đang gọi → ghi nhật ký. Khóa lặp lại vô hại. Mở khóa chỉ đổi lại thành `ACTIVE`: các phiên đã thu hồi không sống lại.

## Kịch bản luyện với gia sư AI do admin quản lý

Danh mục nằm trong bảng `scenario` (migration V18, nạp sẵn 36 kịch bản nháp). Trang **Kịch bản AI** cho admin thêm, sửa và ẩn mà không cần viết migration. App Android đọc bản rút gọn ở `GET /api/ai/scenarios` (đã hiện chủ đề đang hiện, không có vai AI, câu mở đầu, mẫu câu: các trường đó chỉ cần khi bắt đầu buổi luyện).

Đây là danh sách **riêng** với "Chủ đề" ghép cặp (hai khái niệm khác nhau, cố ý không gộp): chủ đề ghép cặp là nhãn để hai người tìm thấy nhau, kịch bản AI là tình huống nhập vai có vai, bối cảnh, câu mở đầu, mức khó.

Quy tắc:
- **Mã kịch bản** (ví dụ `booking_a_taxi`): chữ thường, số, dấu gạch dưới, bắt đầu bằng chữ cái, 3 đến 40 ký tự. **Không đổi được sau khi tạo** vì buổi luyện sau này tham chiếu theo mã. Trùng mã thì `409 SCENARIO_ID_EXISTS`.
- **Không có nút xóa.** Muốn bỏ thì **ẩn**: kịch bản biến khỏi app và không bắt đầu buổi mới được; buổi đã có không bị ảnh hưởng.
- Các trường chữ (tên, vai AI, bối cảnh, việc cần làm, câu mở đầu, mẫu câu) viết bằng **tiếng Anh** vì được thay vào lời dặn cho gia sư AI. Giới hạn: tên 80, vai 120, bối cảnh 1000, việc cần làm 500, câu mở đầu 500, mỗi mẫu câu 120 ký tự.
- **Mức khó** A1 đến C2. **Mục tiêu**: 1 đến 5 mục trong DAILY, TRAVEL, WORK, EXAM, FUN (cùng bộ giá trị với hồ sơ người dùng). **Mẫu câu**: 3 đến 5 câu. **Thời lượng** dạng `thấp-cao` phút (ví dụ `5-10`, thấp không lớn hơn cao, tối đa 60).
- Đổi **mức khó** chỉ ảnh hưởng buổi luyện bắt đầu sau đó (buổi sau này sẽ ghi lại mức lúc bắt đầu).
- Mỗi thao tác ghi nhật ký (`CREATE_SCENARIO`, `UPDATE_SCENARIO`, `HIDE_SCENARIO`, `SHOW_SCENARIO`), đối tượng loại `SCENARIO`. Nhật ký sửa chỉ ghi **tên** các trường đã đổi ("Sửa: tên, mức khó"), không ghi nội dung. Không đổi gì thật thì không ghi.
- Chưa làm: bản nháp do LLM soạn để admin duyệt (làm sau khi nối LLM thật), trạng thái nháp riêng (hiện chỉ có "đang hiện" và "đã ẩn"; tạo với "Hiện ngay" bỏ chọn là cách soạn trước), số buổi luyện của từng kịch bản (chờ có bảng buổi luyện AI).

## Giới hạn hiện tại (nói thẳng)

- "Đang online" đếm từ sổ WebSocket trong RAM của **một** máy chủ (đủ cho cách triển khai hiện tại, không đúng nếu chạy nhiều bản backend).
- **Thời gian chờ ghép và tỉ lệ hủy tìm** lấy từ bảng `match_queue_log` (migration V15, mỗi lần rời hàng đợi ghi một dòng với kết cục `MATCHED`, `CANCELLED`, `DISCONNECTED` hoặc `BANNED`), nên **chỉ có từ khi có bảng này**; người còn đang chờ chưa được tính. Thời gian chờ chỉ tính lượt được ghép. Tỉ lệ hủy = lượt tự hủy chia cho lượt đã kết thúc (ghép được, hủy, rớt mạng); lượt bị admin khóa lúc chờ không tính. Dòng nhật ký cũ hơn 100 ngày được dọn tự động (`MatchQueueLogCleanupJob`, chỉnh bằng `pairup.match.queue-log-retention`, phải từ 90 ngày trở lên để dashboard luôn đủ số liệu).
- **Trang Hệ thống** chỉ cho biết tình trạng của MỘT máy chủ backend (máy đang trả lời) từ lúc nó khởi động; không có lịch sử hay cảnh báo. Khi Redis ngừng hẳn thì chính API này trả 500 (kiểm tra thu hồi token cần Redis), nên `Redis: Không trả lời` chỉ hiện trong lúc Redis chập chờn.
- **Gợi ý AI cho báo cáo** (chấm điểm độc hại bằng `ml-service`, xem [ml-service.md](ml-service.md)): backend điền `aiStatus` (`PENDING`, `DONE`, `FAILED`, `NONE`), `aiLabel` (`TOXIC` hoặc `OK`), `aiScore` (0 đến 1, điểm cao nhất trong các tin của người bị báo cáo) và `aiReason` khi `pairup.ml.mode=http`; mặc định `off` thì các cột này trống. Chỉ báo cáo theo cuộc trò chuyện được chấm (báo cáo theo buổi ghép cặp không có chat chữ). **Chỉ là gợi ý**: precision khoảng 60% đến 67% nên sẽ có báo nhầm. Báo cáo chấm lỗi (`FAILED`) vẫn nằm trong hàng chờ, chỉ thiếu điểm; chấm lại bằng nút "Chấm lại" ở chi tiết báo cáo hoặc "Chấm lại báo cáo lỗi" ở trang Báo cáo (nút sau cũng dọn hàng thư chết `report.triage.dlq`; báo lỗi `ML_DISABLED` nếu ml-service đang tắt). Các thao tác này ghi nhật ký `RETRIAGE_REPORT`. Biểu đồ ghép cặp theo giờ gộp mọi ngày của khoảng chọn theo giờ Việt Nam, "tỉ lệ tìm được bạn" là lượt được ghép chia cho mọi lượt tìm đã kết thúc trong giờ đó (khác "tỉ lệ thành công", là buổi nói được từ 60 giây). Tỉ lệ tin bị chấm độc hại chỉ tính trên tin của người bị báo cáo trong các cuộc trò chuyện đã bị báo cáo, **không phải** tỉ lệ độc hại của toàn bộ chat; báo cáo được chấm trước migration V28 không có số tin nên không được cộng vào tỉ lệ này. Số liệu gia sư AI (độ trễ, lỗi, mô hình) đã có ở trang "Gia sư AI", với các giới hạn ghi ở đó (chưa có circuit breaker; số đo gợi ý và bộ nhớ chỉ có từ khi có bảng `ai_call_log`).
- Danh sách phiên và báo cáo phân trang theo số trang; người dùng, nhật ký, góp ý phân trang theo mã (tải thêm).

## Việc cần làm trước khi deploy thật

- Đặt `ADMIN_EMAIL`, `ADMIN_PASSWORD` riêng (đừng dùng `admin@pairup.test` / `Admin1234` mặc định của compose dev).
- `ADMIN_COOKIE_SECURE=true` khi chạy HTTPS, và `ADMIN_ALLOWED_ORIGINS` đúng tên miền web admin.
- Đặt web admin sau TLS (Nginx của VPS), nên thêm giới hạn truy cập theo IP hoặc VPN nếu có thể.

## Kiểm thử

- Backend: `AdminAuthTest`, `AdminUserTest`, `AdminReportTest`, `AdminReportChatTest` (đoạn chat có ảnh, tin đã sửa, đã thu hồi), `AdminSessionTest`, `AdminLogFeedbackTest`, `AdminMetricsTest`, `AdminAiMetricsTest` (số liệu gia sư AI: buổi, lời đáp, độ trễ p50/p95, kiểm lỗi, nhận xét, mô hình, hạn mức và bộ đếm Redis) (chạy trên PostgreSQL và Redis thật bằng Testcontainers, đi qua cả Spring Security).
- Web: `npm test` (client API: token, làm mới dùng chung, lỗi; các trang đăng nhập, người dùng, chi tiết người dùng, chi tiết báo cáo, tổng quan, hệ thống, gia sư AI; định tuyến và chặn trang khi chưa đăng nhập).
