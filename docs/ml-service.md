# ml-service: bộ phân loại tin nhắn độc hại

Tài liệu cho người làm backend và người đọc báo cáo đồ án. Mã nguồn: `ml-service/` (FastAPI) và `backend/src/main/java/com/pairup/report/triage/` (phía backend). Notebook huấn luyện và mọi kết quả đo: `ml-service/machine-learning.ipynb`.

## 1. Để làm gì

Khi người dùng báo cáo một cuộc trò chuyện, backend nhờ `ml-service` chấm điểm các tin nhắn của **người bị báo cáo** để admin thấy báo cáo nào đáng xem trước (web admin sắp báo cáo theo số người báo cáo và điểm AI). Đây chỉ là **gợi ý**: mô hình không tự khóa ai, admin vẫn quyết định.

Nếu `ml-service` hỏng hoặc chưa bật, **báo cáo vẫn vào hàng chờ** của admin bình thường, chỉ thiếu điểm AI.

## 2. Kiến trúc

```
POST /api/reports (conversationId)
   └─ ghi report (ai_status = PENDING) + hộp thư đi (outbox) trong CÙNG giao dịch
        └─ RabbitMQ  report.triage  →  ReportTriageWorker
             ├─ lấy tối đa 200 tin chữ gần nhất của người bị báo cáo, đến lúc báo cáo
             ├─ POST http://ml-service:8000/classify  {"texts": [...]}
             └─ ghi report.ai_status / ai_label / ai_score / ai_reason

ml-service:  tin nhắn → bộ đoán ngôn ngữ ─┬─ tiếng Anh: TF-IDF theo từ + hồi quy logistic, ngưỡng 0,20
                                           └─ tiếng Việt: TF-IDF theo từ + ký tự + hồi quy logistic, ngưỡng 0,30
```

- Báo cáo theo **buổi ghép cặp** (gọi tiếng, không có chat chữ) không được chấm: `ai_status` giữ `NONE`.
- Bật bằng `pairup.ml.mode=http` (biến `ML_MODE`), địa chỉ `ML_BASE_URL`. Mặc định `off`.
- Việc đi qua hộp thư đi nên **không mất và không có việc ma** (xem `docs/messaging.md`, mục 2). Tin trùng an toàn: báo cáo đã `DONE` thì bỏ qua.

### Kết luận gộp cho một báo cáo

| Cột | Cách tính |
|---|---|
| `ai_label` | `TOXIC` nếu có ít nhất một tin `TOXIC`, ngược lại `OK` |
| `ai_score` | điểm **cao nhất** trong các tin của người bị báo cáo (0 đến 1, 3 chữ số thập phân) |
| `ai_reason` | một câu tiếng Việt: số tin vượt ngưỡng, điểm cao nhất, số tin Anh/Việt, phiên bản mô hình. Không chép nội dung tin |
| `ai_status` | `PENDING` (đang chờ chấm), `DONE`, `FAILED` (ml-service lỗi sau 3 lần thử), `NONE` (không có tin chữ để chấm) |

Tin đã **sửa** được chấm cả bản gốc lẫn bản sửa (không né được bằng cách sửa lại sau). Tin ảnh không chấm.

## 3. API của ml-service

Chỉ gọi từ mạng nội bộ Docker; **không có xác thực và không mở cổng ra ngoài**.

`POST /classify`

```json
{"texts": ["You are an idiot", "Cảm ơn bạn nhiều nhé"]}
```
→
```json
{"modelVersion": "logreg-v1",
 "results": [{"language": "en", "score": 1.0, "label": "TOXIC"},
             {"language": "vi", "score": 0.005, "label": "OK"}]}
```

- 1 đến 500 tin mỗi yêu cầu (backend gửi tối đa 200); quá thì 422. Kết quả cùng thứ tự và số lượng với đầu vào.
- Tin dài quá 2000 ký tự bị cắt. Tin rỗng hoặc toàn khoảng trắng: điểm 0, nhãn `OK`.
- `GET /health`: 200 khi mô hình đã nạp; **503** nếu thiếu file mô hình (khi đó `/classify` cũng trả 503).

## 4. Dữ liệu và giấy phép

| Bộ | Ngôn ngữ | Dùng để | Giấy phép |
|---|---|---|---|
| Civil Comments (Jigsaw), `google/civil_comments` | Anh | huấn luyện và đo tiếng Anh. Nhãn: `toxicity >= 0,5` là độc hại (8% mẫu) | CC0-1.0 theo thẻ Hugging Face |
| ViHSD, `uitnlp/vihsd` | Việt | huấn luyện và đo tiếng Việt. Nhãn 0 CLEAN; 1 OFFENSIVE và 2 HATE đều tính là độc hại (17% mẫu) | Trang Hugging Face ghi MIT; README gốc ghi chỉ cho nghiên cứu. **Nhóm chưa đối chiếu LICENSE trong repo gốc**, cần xác nhận trước khi nộp báo cáo |

Dữ liệu và mô hình **không nằm trong Git** (`ml-service/.gitignore`). ViHSD là bộ có điều kiện truy cập: phải đăng nhập Hugging Face và đồng ý điều kiện mới tải được. Mọi tập val/test đã được **bỏ các câu trùng với tập huấn luyện** (chống rò rỉ).

## 5. Kết quả đo

### Tập test (đo MỘT lần, sau khi chốt ngưỡng trên tập val)

Quy trình đo đúng như service chạy thật: bộ đoán ngôn ngữ → mô hình → ngưỡng riêng của ngôn ngữ.

| | Tiếng Anh | Tiếng Việt |
|---|---|---|
| Số tin (tỷ lệ độc hại) | 95.645 (8,0%) | 5.794 (17,9%) |
| Bảng nhầm lẫn TP / FN / FP / TN | 5.404 / 2.252 / 3.585 / 84.404 | 750 / 286 / 363 / 4.395 |
| **TPR** (bắt được tin độc hại) | **70,6%** | **72,4%** |
| **FPR** (báo nhầm tin sạch) | **4,1%** | **7,6%** |
| Precision / F1 | 60,1% / 0,649 | 67,4% / 0,698 |
| Accuracy | 93,90% (mốc "luôn đoán sạch": 92,0%) | 88,80% |
| **AUC** | **0,9484** | **0,9164** |

Ngưỡng: tiếng Anh 0,20, tiếng Việt 0,30. Chọn theo nguyên tắc "bỏ sót nghiêm trọng hơn báo nhầm" (báo nhầm chỉ làm admin đọc thêm một đoạn chat): ngưỡng cao nhất mà TPR còn trên khoảng 70% và FPR không quá khoảng 6% (tiếng Việt không có ngưỡng nào đạt cả hai nên ưu tiên TPR). Kết quả test khớp val (Anh 71,1% / 4,1%; Việt 74,4% / 8,1%), nên ngưỡng không bị quá khớp với val.

Vì accuracy dễ đánh lừa (tin độc hại chỉ 8%), báo cáo dùng TPR, FPR, ROC/AUC.

### Các thí nghiệm dẫn tới thiết kế hiện tại (tập val)

| Thí nghiệm | AUC | Ghi chú |
|---|---|---|
| Logistic tiếng Anh, 300 nghìn mẫu | 0,9326 | mô hình cơ sở đầu tiên |
| Logistic tiếng Anh, toàn bộ 1,8 triệu mẫu, từ điển 200 nghìn | **0,9478** | mô hình Anh đang dùng |
| DistilBERT đa ngôn ngữ, tiếng Anh (200 nghìn mẫu, 1 vòng) | 0,9439 | không thắng logistic |
| Mô hình tiếng Anh chấm tin tiếng Việt | **0,5471** | gần như đoán bừa: chứng minh cần dữ liệu tiếng Việt |
| Logistic tiếng Việt, theo từ | 0,9148 | |
| Logistic tiếng Việt, từ + ký tự | **0,9248** | mô hình Việt đang dùng (n-gram ký tự bắt tốt tiếng lóng, viết tắt, không dấu) |
| DistilBERT đa ngôn ngữ, tiếng Việt (3 vòng) | 0,9168 | không thắng logistic |
| Một mô hình chung cho cả hai ngôn ngữ | Anh 0,9406 / Việt 0,8920 | thua hai mô hình riêng |
| Chọn mô hình theo chữ có dấu tiếng Việt | Anh 0,9477 / Việt 0,8871 | bỏ sót 7,4% tin Việt không dấu |
| Chọn mô hình bằng bộ đoán ngôn ngữ (đang dùng) | Anh 0,9475 / Việt 0,9247 | gần bằng "biết trước ngôn ngữ" (0,9478 / 0,9248) |

Bộ đoán ngôn ngữ huấn luyện trên chữ đã **xóa dấu** nên nhận ra cả tiếng Việt không dấu ("dit me cai quy trinh"): nhận đúng 99,5% tin Việt và chỉ 0,3% tin Anh bị đoán nhầm là Việt. Phần lớn "tin Việt bị đoán là tiếng Anh" thực ra là bình luận tiếng Anh lẫn trong ViHSD.

### Vì sao chọn logistic thay vì DistilBERT

- Độ chính xác ngang hoặc nhỉnh hơn ở cả hai ngôn ngữ trong thí nghiệm của nhóm (DistilBERT chỉ huấn luyện trên một phần dữ liệu và chưa tinh chỉnh siêu tham số, nên đây là kết luận cho **ngân sách này**, không phải kết luận chung về DistilBERT).
- Nhỏ và nhanh: chạy được trên CPU của VPS khoảng 4 GB RAM, không cần GPU.
- Dễ giải thích.

### Kích thước và độ trễ (đo thật)

| | Giá trị |
|---|---|
| Tổng file mô hình | 14,3 MB (mô hình Anh 9,6; mô hình Việt 2,1; bộ đoán ngôn ngữ 2,6) |
| Ảnh Docker | 583 MB trên đĩa (phần lớn là Python và scikit-learn/scipy) |
| RAM của container | khoảng 195 MiB sau khi nạp mô hình và sau 300 yêu cầu |
| Độ trễ trong mạng Docker (backend gọi ml-service) | **1 tin: trung vị 2,9 ms, p95 3,8 ms; lô 200 tin: trung vị 13,1 ms, p95 14,0 ms** |
| Độ trễ trong tiến trình (không qua HTTP) | 2,2 ms mỗi tin (Anh), 2,6 ms (Việt) |

Đo bằng gọi từng yêu cầu trong cùng mạng Docker, kết nối giữ sống. Đo từ máy Windows qua cổng ánh xạ của Docker Desktop thì thấy khoảng 48 ms mỗi yêu cầu: đó là chi phí của lớp chuyển cổng, không phải của mô hình.

## 6. Giới hạn cần nói thẳng

- **Nhãn có nhiễu** ở cả hai bộ (Civil Comments tính cả giọng gay gắt khi tranh luận chính trị là độc hại; ViHSD có mẫu nhãn 2 là bàn chính trị, nhãn 0 lại có câu chửi). Trần điểm vì thế thấp hơn 1 rất nhiều.
- **Precision chỉ 60% đến 67%**: admin sẽ thấy khá nhiều báo nhầm. Mô hình chỉ để xếp thứ tự, không để kết luận.
- Dữ liệu là bình luận tin tức (tiếng Anh) và bình luận mạng xã hội (tiếng Việt), **không phải chat luyện nói của PairUp** nên có thể lệch phân phối.
- Tiếng Việt chỉ có khoảng 24 nghìn mẫu huấn luyện; tập val tiếng Việt chỉ khoảng 420 tin độc hại, nên các chỉ số tiếng Việt dao động vài điểm phần trăm và chênh lệch nhỏ giữa các mô hình chưa chắc có ý nghĩa.
- Người dùng có thể cố tình né (viết lách, tách chữ, ký hiệu); bộ đoán ngôn ngữ học từ hai nguồn dữ liệu khác phong cách nên có thể học "phong cách nguồn" phần nào.
- Báo cáo chỉ chấm **tin chữ của người bị báo cáo**; lời lẽ độc hại bằng giọng nói (gọi tiếng) và bằng ảnh không được chấm.
- Chưa có cơ chế huấn luyện lại tự động từ quyết định của admin.

## 7. Vận hành

### Chạy thử trên máy

Cần thư mục `ml-service/models` (7 file `.pkl`, xem mục 8). Không có Docker:

```powershell
cd ml-service
.\.venv\Scripts\Activate.ps1
python -m uvicorn app.main:app --port 8000
```

Có Docker (bản dev): `docker compose -f deploy/docker-compose.dev.yml --profile ml up -d --build ml-service`, rồi chạy backend bằng IDE với `ML_MODE=http`. Bản chạy thật (`docker-compose.prod.yml`) luôn có `ml-service`, `ML_MODE` mặc định `http`; bản thử nghiệm (`docker-compose.yml`) mặc định `ML_MODE=off`, bật bằng `--profile ml` và `ML_MODE=http`.

### Đưa mô hình lên máy chủ

File `.pkl` **không nằm trong Git** (lý do: giấy phép ViHSD chưa xác nhận, và là file nhị phân sinh ra từ notebook). Chép thư mục `ml-service/models` từ máy đã huấn luyện lên máy chủ (cùng đường dẫn `ml-service/models`, hoặc đặt `ML_MODELS_DIR` trong `prod.env`). Container gắn nó **chỉ đọc** vào `/models`. Đổi mô hình = chép file mới rồi `docker compose restart ml-service`.

File `.pkl` chỉ đọc đúng với phiên bản thư viện đã dùng để huấn luyện, vì vậy `ml-service/requirements.txt` **ghim chính xác** scikit-learn 1.9.1, numpy 2.4.6, scipy 1.17.1, joblib 1.6.0. Huấn luyện lại bằng phiên bản khác thì phải cập nhật cả file này.

### Khi ml-service chưa chạy hoặc lỗi

- `ml-service` không phản hồi: worker thử 3 lần (nghỉ 1 giây, 2 giây), rồi việc vào `report.triage.dlq` và `ai_status = FAILED` (kèm lý do). **Báo cáo vẫn nằm trong hàng chờ**, `status` vẫn `PENDING`.
- Chấm lại báo cáo `FAILED` khi ml-service đã sống lại: trên web admin, bấm **Chấm lại** ở chi tiết báo cáo (một báo cáo), hoặc **Chấm lại báo cáo lỗi** ở trang Báo cáo (tất cả, tối đa 200 mỗi lần, và dọn luôn hàng thư chết `report.triage.dlq`). Hai nút đều xếp lại việc `report.triage` qua hộp thư đi và ghi nhật ký `RETRIAGE_REPORT`. Trang Hệ thống hiện số việc đang ở hàng thư chết. Không cần động tới RabbitMQ.
- Container không healthy: thường do thiếu file mô hình. `docker compose logs ml-service` sẽ báo `Thiếu file mô hình trong /models`.

## 8. Tái tạo mô hình

Chạy lại `ml-service/machine-learning.ipynb` (Jupyter trong `ml-service/.venv`). Notebook lưu 7 file vào `ml-service/models/`:

| File | Nội dung |
|---|---|
| `tfidf.pkl`, `logreg.pkl` | mô hình tiếng Anh |
| `vi_tfidf_word.pkl`, `vi_tfidf_char.pkl`, `vi_logreg.pkl` | mô hình tiếng Việt |
| `lang_tfidf.pkl`, `lang_logreg.pkl` | bộ đoán ngôn ngữ |

Ngưỡng và phiên bản mô hình (`THRESHOLDS`, `MODEL_VERSION`) nằm trong `ml-service/app/pipeline.py`. **Đổi mô hình hay ngưỡng thì chỉ đo lại trên tập val, và đo test một lần duy nhất khi đã chốt.** 
DistilBERT (chỉ để so sánh, không dùng trong `ml-service`) huấn luyện trên Google Colab, GPU T4, bằng Hugging Face `Trainer`, mô hình nền `distilbert-base-multilingual-cased`, `max_length` 128, batch 32, số 16 bit (fp16):

| | Dữ liệu | Số vòng | Tốc độ học | Thời gian huấn luyện |
|---|---|---|---|---|
| Tiếng Anh | 200 nghìn mẫu ngẫu nhiên của train | 1 | 2e-5 | chưa ghi (6.250 bước) |
| Tiếng Việt | toàn bộ train ViHSD (24.046 mẫu) | 3 | 3e-5 | 3,1 phút (2.256 bước) |

Mã Colab không nằm trong repo; các tham số trên đủ để dựng lại. Kết quả AUC xem mục 5.

## 9. Kiểm thử

- `ml-service`: `pytest` trong `ml-service/` (cài `requirements-dev.txt`). 14 test: quy trình chấm điểm (Anh, Việt có dấu và không dấu, thứ tự, tin rỗng, tin quá dài) và API (đủ kết quả, 422 khi sai dạng, 503 khi chưa nạp mô hình). Các test cần mô hình sẽ **tự bỏ qua** nếu thiếu `models/`.
- Backend: `TriageVerdictTest` (gộp kết quả), `HttpMlClientTest` (bộ gọi HTTP với máy chủ giả: kiểm tra câu trả lời, quá hạn, không nối được), `ReportTriageTest` (xếp việc khi tạo báo cáo, chỉ chấm tin của người bị báo cáo, tin đã sửa, giới hạn 200 tin, tin trùng, thử lại, FAILED, và đường đi đủ qua RabbitMQ thật).
