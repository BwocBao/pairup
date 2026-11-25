# Hàng đợi việc nền: RabbitMQ và hộp thư đi (outbox)

Tài liệu cho người làm backend. Mã nguồn: `backend/src/main/java/com/pairup/messaging/` (hạ tầng), `ai/worker/` (worker), `ai/llm/` (cổng gọi LLM).

## 1. Để làm gì

Việc **chậm hoặc có thể hỏng** (gọi LLM, chấm điểm, gọi `ml-service`) không chạy trong yêu cầu của người dùng. API ghi việc vào hàng đợi rồi trả lời ngay; worker làm sau, tối đa 1 đến 2 việc cùng lúc để không quá tải nhà cung cấp LLM.

| Hàng đợi | Người gửi → worker | Trạng thái |
|---|---|---|
| `ai.chat` | `/app/ai/say` (WebSocket) → worker hội thoại | **Có worker** (`AiChatWorker`, dùng LLM giả): điền lời đáp vào lượt đã lưu rồi đẩy từng câu về app, xem mục 8 |
| `ai.correction` | cùng lúc với `ai.chat` (`/app/ai/say`) → worker sửa lỗi | **Có worker** (`AiCorrectionWorker`, dùng LLM giả), xem mục 9 |
| `ai.feedback` | `POST /api/ai/sessions/{id}/end` → worker chấm điểm | **Có worker** (`AiFeedbackWorker`, xem mục 7) |
| `ai.memory` | sau `ai.feedback` (nhận xét OK) → worker bộ nhớ gia sư (`memory.v1`) | `AiMemoryWorker` (mục 11) |
| `report.triage` | `POST /api/reports` (theo cuộc trò chuyện) → worker chấm điểm độc hại bằng `ml-service` | **Có worker** (`ReportTriageWorker`), chỉ chạy khi `pairup.ml.mode=http`; xem mục 12 và `docs/ml-service.md` |
| `*.dlq` | hàng **thư chết** của từng hàng đợi trên | Có |

Chưa chuyển sang đây: `push.send` (thông báo đẩy FCM, vẫn chạy bằng bể luồng `pushExecutor`) và email (cố ý giữ nguyên, xem `AsyncConfig.mailExecutor`).

## 2. Vì sao có bảng `outbox_event`

Nếu API vừa lưu dữ liệu vừa gửi thẳng sang RabbitMQ thì hai việc đó **không thể cùng thành công hoặc cùng thất bại**:

- lưu xong mà RabbitMQ đang chết → việc bị **mất**;
- gửi xong mà giao dịch lùi lại → có việc cho dữ liệu **không tồn tại**.

Cách làm (transactional outbox):

```
API (trong 1 giao dịch):  lưu dữ liệu nghiệp vụ  +  OutboxService.enqueue(...)  → ghi 1 dòng outbox_event
                          └── commit ──┐
Sau commit:  luồng nền "gửi nhanh" (publishNow) đẩy dòng đó sang RabbitMQ ngay
Nếu hỏng (RabbitMQ chết, server sập, hàng chờ đầy):  OutboxRelay quét mỗi 2 giây và gửi bù
```

- Giao dịch lùi lại thì dòng outbox cũng lùi → **không có việc ma**.
- `enqueue` dùng `Propagation.MANDATORY`: gọi ngoài giao dịch là lỗi lập trình, Spring ném lỗi ngay.
- Gửi: khóa dòng bằng `SELECT ... FOR UPDATE SKIP LOCKED` (nhiều bản server, hoặc gửi nhanh với gửi bù, không giành cùng một dòng), gửi tin **persistent** kèm **publisher confirm**, chỉ khi RabbitMQ xác nhận và tin tìm được hàng đợi mới đánh dấu `SENT`.
- Gửi lỗi: `attempts` tăng, `last_error` ghi lý do, giờ thử lại lùi dần 1, 2, 4... tối đa 60 giây. **Không bao giờ bỏ cuộc** (RabbitMQ chết lâu cũng không mất việc); dòng kẹt từ 10 lần trở lên được ghi cảnh báo trong log.
- Dòng `SENT` được dọn sau 7 ngày (`OutboxCleanupJob`).

### Bảo đảm và giới hạn: "ít nhất một lần"

Server có thể sập **sau khi RabbitMQ xác nhận nhưng trước khi commit đánh dấu SENT** → dòng được gửi lại → **tin trùng**. Đây là bản chất của mọi hệ thống gửi tin đáng tin cậy; cách xử lý là **nơi nhận chịu được tin trùng** (mục 4), không phải cố cấm trùng.

Giao dịch gửi giữ khóa dòng trong lúc chờ xác nhận (tối đa `pairup.outbox.confirm-timeout`, 5 giây, thường vài mili giây) và chiếm một kết nối CSDL trong lúc đó.

## 3. Hạ tầng RabbitMQ

- Một exchange direct `pairup.work`; routing key = tên hàng đợi. Hàng đợi **classic, durable**, tin **persistent** → còn sau khi RabbitMQ khởi động lại. Chưa dùng quorum queue vì chỉ có một nút.
- Thư chết: hàng đợi khai báo `x-dead-letter-exchange=pairup.dlx`; việc bị từ chối (không quay lại hàng đợi) nằm ở `{tên}.dlq`.
- Khai báo ở `MessagingConfig`; Spring tự tạo khi kết nối. **Đổi tham số của hàng đợi đã tồn tại thì RabbitMQ từ chối** (phải xóa hàng đợi cũ): đổi cấu trúc là việc cần cân nhắc.
- Bên nhận: `acknowledge-mode: auto` (xác nhận **sau khi** worker chạy xong không lỗi; sập giữa chừng thì RabbitMQ giao lại), `prefetch: 1`, `default-requeue-rejected: false`.
- `/actuator/health` **không** tính RabbitMQ (cùng lý do với mail): RabbitMQ chết chỉ làm việc nền chậm, việc đã ghi vẫn được gửi khi nó sống lại.

## 4. Viết worker mới

1. Nhận `org.springframework.amqp.core.Message` bằng `@RabbitListener(queues = Queues.XXX)`, tự đọc JSON và **kiểm tra** (sai thì ném `AmqpRejectAndDontRequeueException`: vào thư chết ngay, không thử lại vô ích).
2. Bọc phần xử lý trong `WorkRetry.run(...)`: lỗi tạm thời thử lại tối đa 3 lần (nghỉ 1 giây, 2 giây); hết lần thì việc sang `*.dlq`. Lỗi vĩnh viễn: ném thẳng `AmqpRejectAndDontRequeueException` bên trong để không bị thử lại.
3. **Xử lý lặp lại an toàn (idempotent)**: kiểm tra việc đã làm chưa trước khi tốn tiền (gọi LLM), và ghi kết quả bằng `INSERT ... ON CONFLICT DO NOTHING` theo khóa duy nhất (ví dụ `ai_turn UNIQUE(session_id, turn_index)`). Hai worker cùng nhận một việc thì vẫn chỉ một dòng.
4. Gửi việc từ nghiệp vụ: trong `@Transactional`, gọi `outboxService.enqueue(Queues.XXX, bản ghi hoặc Map)`.

`AiChatWorker` là mẫu. Cổng gọi LLM là `LlmClient`, có hai bản: `FakeLlmClient` (`pairup.ai.llm.mode=fake`, mặc định, chỉ để thử) và `GeminiLlmClient` (`pairup.ai.llm.mode=gemini`, xem mục 10): **không để chế độ fake khi chạy thật với người dùng**.

## 5. Vận hành

- Dev: `docker compose -f deploy/docker-compose.dev.yml up -d` bật thêm RabbitMQ; giao diện quản trị http://localhost:15672 (pairup / pairup), chỉ mở cho máy bạn.
- Chạy thật (`docker-compose.prod.yml`): RabbitMQ **không mở cổng nào ra ngoài**, mật khẩu qua `RABBITMQ_PASSWORD` trong `prod.env`. Xem hàng đợi:
  `docker compose --env-file deploy/prod.env -f deploy/docker-compose.prod.yml exec rabbitmq rabbitmqctl list_queues name messages`
- **Việc nằm ở `*.dlq`**: là việc đã lỗi hết số lần thử. Xem nội dung bằng giao diện quản trị (dev) hoặc `rabbitmqadmin`; sửa nguyên nhân rồi chuyển tin về hàng đợi chính (shovel hoặc gửi lại thủ công). Chưa có trang admin cho việc này.
- **Dòng outbox kẹt**: `select id, routing_key, attempts, last_error, next_attempt_at from outbox_event where status = 'PENDING' order by id;`
- Bộ nhớ: RabbitMQ giới hạn 512 MB trong compose chạy thật (ước lượng, **chưa đo dưới tải**; xem `docker stats`).

## 6. Kiểm thử

`OutboxTest` và `AiChatWorkerTest` chạy với RabbitMQ thật (Testcontainers): gửi nhanh sau commit, giao dịch lùi thì không có việc, gửi bù, gửi lỗi lùi giờ thử lại, nhiều bản gửi bù cùng lúc không gửi trùng (`SKIP LOCKED`), dọn dòng cũ, đường đi trọn vẹn tới `ai_turn`, tin trùng, hai worker giành một việc, lỗi tạm thời được thử lại, lỗi vĩnh viễn vào thư chết.

## 7. Worker nhận xét cuối buổi (`ai.feedback`)

Mã: `ai/worker/AiFeedbackWorker.java` (worker), `ai/scoring/` (công thức), `ai/service/AiFeedbackService.java` (đọc kết quả).

```
POST /api/ai/sessions/{id}/end  (một giao dịch):  đóng buổi + cộng phút luyện (PracticeService) + outbox.enqueue(ai.feedback, {sessionId})
  → RabbitMQ → AiFeedbackWorker:
      1. buổi phải ENDED và chưa xóa (ABANDONED: bỏ qua, không nhận xét; đã xóa: bỏ qua im lặng; không tồn tại: thư chết)
      2. đã có dòng ai_feedback → dừng (tin trùng)
      3. chưa đủ dữ liệu (dưới 3 lượt, hoặc dưới 40 từ và dưới 60 giây nói) → ghi INSUFFICIENT, KHÔNG gọi AI
      4. LlmClient.assess → AssessmentParser kiểm tra JSON; sai định dạng thì gọi lại 1 lần; vẫn sai → ghi FAILED
      5. ScoreCalculator tính điểm bằng công thức cố định → ghi OK
  → GET /api/ai/sessions/{id}/feedback: PENDING cho tới khi có dòng ai_feedback
```

- **Điểm KHÔNG do AI quyết định.** AI chỉ trả `vocab_appropriateness` (0..100), từ mới, điểm mạnh và gợi ý. Mọi điểm còn lại do `ScoreCalculator` (hàm thuần, test từng con số) tính từ các lượt đã lưu. Hằng số ở `pairup.ai.score.*`; đổi công thức thì đổi `pairup.ai.score.version` (điểm cũ giữ nguyên, không tính lại).
- **Dữ liệu đầu vào** nằm ở `ai_turn`: `learner_text`, `stt_confidence` (độ tin cậy nhận dạng giọng, 0..1, app báo), `speaking_seconds` (app báo), `correction` (thẻ sửa lỗi của worker sửa lỗi sau này). Thiếu số liệu thì tiêu chí liên quan là `null` và bị bỏ khỏi điểm tổng (trọng số các tiêu chí còn lại chia lại cho tổng bằng 1).
- **Lỗi tạm thời** (AI sập, CSDL chập chờn): `WorkRetry` thử 3 lần. Hết lần thì việc vào `ai.feedback.dlq` **và** buổi được ghi `FAILED`, để app không chờ nhận xét mãi.
- **Ghi lặp lại an toàn:** khóa chính `ai_feedback.session_id` + `ON CONFLICT DO NOTHING`; ghi nhận xét giữ khóa `FOR SHARE` trên dòng buổi nên không có nội dung hội thoại nào sống sót nếu người dùng xóa buổi đúng lúc đó.
- **Phút luyện** được cộng lúc `end`, KHÔNG chờ worker: AI chậm hoặc hỏng không làm mất mục tiêu hôm nay của người dùng (khác với đặc tả gốc, chỗ này đã ghi chú trong đặc tả).
- **Tự nâng trình độ:** ngay sau khi ghi nhận xét `OK`, worker gọi `LevelUpService.evaluate` (một giao dịch riêng; xem javadoc lớp đó). Lỗi ở bước này được `WorkRetry` thử lại; lần thử sau thấy nhận xét đã có thì chỉ đánh giá lại bước nâng (vô hại, không bao giờ nâng hai lần vì khóa dòng người dùng và mốc `level_changed_at` mới).
- Sau khi ghi nhận xét OK (và đánh giá nâng trình độ) worker xếp việc `ai.memory` qua `AiMemoryService.schedule` (hộp thư đi): xem mục 11.

## 8. Worker hội thoại (`ai.chat`)

Mã: `ai/service/AiConversationService.java` (nhận lượt nói), `ai/worker/AiChatWorker.java`, `ai/realtime/AiEventPublisher.java` (đẩy sự kiện). Giao thức với app: `docs/websocket.md` mục 15.

```
/app/ai/say  → AiConversationService.say (một giao dịch):
                 khóa dòng ai_session, kiểm tra, LƯU lượt nói (ai_turn.reply_status = PENDING), outbox.enqueue(ai.chat, {sessionId, turnIndex})
               sau commit: gửi ACK cho app
  → RabbitMQ → AiChatWorker:
      lượt còn PENDING? → LlmClient.replyStream: mỗi câu xong thì đẩy REPLY_SENTENCE NGAY (SentenceStream, trước mỗi câu kiểm tra lượt còn PENDING)
      → hết luồng: UPDATE ... WHERE reply_status = 'PENDING' (DONE) → đẩy nốt câu cuối + REPLY_END
      hết lần thử → ai_turn FAILED + thư chết + sự kiện ERROR (AI_UNAVAILABLE)
```

- **Lời người học KHÔNG nằm trong việc**, chỉ có `sessionId` và `turnIndex`. Lượt nói được lưu trước khi gia sư đáp nên không mất nếu gia sư lỗi, và vẫn được chấm điểm.
- **Mỗi buổi một lượt chờ gia sư.** Khóa dòng `ai_session` làm hai lượt gửi cùng lúc xếp hàng; lượt thứ hai bị `TURN_PENDING`. Lượt chờ quá `pairup.ai.turn-pending-timeout` (2 phút) bị đánh dấu `FAILED` và không chặn nữa.
- **Ghi lặp lại an toàn:** câu `UPDATE` có điều kiện `reply_status = 'PENDING'`, nên hai worker xử lý cùng một việc thì chỉ một bên ghi và chỉ bên đó đẩy sự kiện.
- **Truyền luồng (streaming):** `LlmClient.replyStream(request, onText)` báo chữ về từng đoạn; `SentenceStream` cắt thành câu bằng đúng quy tắc của `SentenceSplitter` (một câu chỉ phát khi đã có chữ của câu sau, câu cuối phát khi hết luồng) nên các câu y hệt như khi chờ trọn lời đáp. Nhà cung cấp không hỗ trợ (bản giả) thì mặc định báo MỘT đoạn là cả lời đáp. Trước mỗi câu kiểm tra lượt còn `PENDING`: người học bấm Ngắt (`CANCELLED`) thì ném `StreamAbortedException`, client đóng kết nối và bỏ phần còn lại (đỡ tốn token). **Thử lại chỉ khi CHƯA phát câu nào**: đã phát rồi mà luồng đứt thì giữ phần đã phát làm lời đáp (`DONE`, `REPLY_END` kèm phần đó), không thử lại vì sẽ phát trùng.
- **Thứ tự tin gửi xuống:** `broker.setPreservePublishOrder(true)`, để các `REPLY_SENTENCE` đến đúng thứ tự (xem `WebSocketConfig`).
- **Giới hạn:** bộ phát tin là SimpleBroker trong RAM của một bản server; nhiều bản server cần broker ngoài.
- **Ngắt lời, gợi ý, giới hạn:** `AiConversationService.interrupt` đặt lượt đang chờ thành `CANCELLED` (câu `UPDATE` của worker có điều kiện `PENDING` nên lời đáp muộn không ghi và không đẩy); `hintContext` + `AiHintService` làm gợi ý (mục 11); mỗi buổi tối đa `pairup.ai.max-turns` lượt và `pairup.ai.max-duration` (chạm thì sự kiện `LIMIT_REACHED`, lượt không được lưu).

**Tiếp tục buổi cũ** (`AiSessionService.resume`, `POST /api/ai/sessions/{id}/resume`): tạo buổi MỚI với `ai_session.resumed_from_id` trỏ buổi cũ (không mở lại buổi cũ vì nó đã chấm điểm, cộng phút, xét nâng trình độ: mở lại sẽ tính hai lần) và `ai_session.opening_line` (V26) là câu mở đầu riêng ("Welcome back! ..." nối câu cuối gia sư đã nói ở buổi cũ); buổi thường để `NULL` và dùng câu mở đầu của kịch bản. Mọi nơi cần "câu gia sư nói trước" (`AiCorrectionWorker.previousLine`, gợi ý, bản ghi gửi AI nhận xét) dùng `COALESCE(s.opening_line, sc.opening_line)`. Gia sư nhớ ngữ cảnh ở `AiChatWorker`: `ChatContext.openingLine` là `null` với buổi tiếp tục (lịch sử đã là phần đầu hội thoại) và `loadHistory` lấy thêm các lượt cuối của buổi cũ (`ai_turn JOIN ai_session ON resumed_from_id`) cho đủ `pairup.ai.max-history-turns`; buổi cũ đã xóa nội dung thì không lọt gì. Quy tắc và lỗi: xem javadoc `resume` và `android-guide.md` ("Tiếp tục buổi cũ"). Tiếp tục tốn một buổi hạn mức (`AiQuota`) như bắt đầu mới. Chỉ nối một cấp: lịch sử lấy từ buổi liền trước, kiến thức xa hơn nằm ở bộ nhớ gia sư (mục 11).

## 9. Worker sửa lỗi (`ai.correction`) và bộ lọc chống chèn lệnh

Mã: `ai/worker/AiCorrectionWorker.java`, `ai/correction/CorrectionParser.java`, `ai/guard/PromptGuard.java`.

```
/app/ai/say → (cùng giao dịch) lưu lượt (reply_status = PENDING, correction_status = PENDING), outbox: ai.chat VÀ ai.correction
  ai.correction → AiCorrectionWorker:
      lượt còn correction_status PENDING? → PromptGuard → LlmClient.correct → CorrectionParser kiểm JSON
      (sai định dạng: gọi lại 1 lần, vẫn sai: FAILED, không thẻ) → UPDATE ai_turn.correction, correction_status DONE
      buổi IMMEDIATE và có lỗi và confidence >= 0,7 → đẩy CORRECTION cho app
  POST /api/ai/sessions/{id}/end → ai.feedback → AiFeedbackWorker CHỜ các lượt còn PENDING (tối đa pairup.ai.feedback-correction-wait) rồi mới chấm
```

- **Thẻ sửa lỗi** lưu theo đặc tả: `{has_error, error_count, error_type, corrected, explanation_vi, confidence}`. Điểm ngữ pháp chỉ tính thẻ có `confidence >= 0,7` (`pairup.ai.score.min-error-confidence`), và app chỉ hiện `CORRECTION` ở cùng ngưỡng đó, nên người dùng không thấy sửa lỗi mà điểm không tính.
- **Lỗi hệ thống** của AI: `WorkRetry` thử lại 3 lần; hết lần thì việc vào `ai.correction.dlq` và lượt đánh dấu `FAILED` (worker nhận xét không chờ mãi). Thiếu thẻ nghĩa là không biết có lỗi hay không: KHÔNG trừ điểm.
- **Worker nhận xét chờ thẻ:** lượt `PENDING` quá `pairup.ai.turn-pending-timeout` (2 phút) coi như lạc việc và không chặn. Hết thời gian chờ thì chấm với các thẻ đã có.
- **PromptGuard** (`ai/guard/`): lời người học đi qua lớp này trước khi đến mô hình (cả hội thoại, sửa lỗi và nhận xét): xóa nhãn giả vai trò (`<system>`, `[INST]`, `<|...|>`, `### system`), ký tự điều khiển và ký tự vô hình; gắn cờ `suspicious` khi gặp cách nói chèn lệnh điển hình. Cờ đi kèm yêu cầu gửi mô hình (`ChatRequest`, `CorrectionRequest`, `AssessRequest`) để lời dặn thật nhắc mô hình giữ vai; cũng ghi log (không ghi nội dung). Bản ghi trong `ai_turn` giữ nguyên lời gốc. Đây là lớp phụ: điểm do công thức cố định tính, và lời dặn thật phải luôn bọc lời người học như DỮ LIỆU.

## 10. LLM thật: Gemini (Google AI Studio)

Mã: `ai/llm/gemini/`. Bật bằng biến môi trường `AI_LLM_MODE=gemini` và `GEMINI_API_KEY=<khóa>` (khóa tạo ở https://aistudio.google.com/apikey). **Không bao giờ ghi khóa vào file cấu hình, log, hay Git.** Thiếu khóa khi đã bật chế độ gemini thì backend không khởi động và báo rõ.

- **Gọi API:** `POST /v1beta/models/{model}:generateContent`, khóa ở header `x-goog-api-key` (không bao giờ trên URL). Đã thử với khóa thật: lời dặn hệ thống, hội thoại nhiều lượt (vai `user` và `model` xen kẽ), JSON có cấu trúc (`responseMimeType` và `responseSchema`), `thinkingConfig.thinkingLevel = minimal` để giảm độ trễ. (`thinkingBudget: 0` bị từ chối 400.)
- **Lời dặn có phiên bản (`ai/prompt/PromptStore`):** nội dung **nguyên văn** từ `PairUp-v2-Prompts.md` nằm ở `src/main/resources/ai/prompts/` (`tutor.v1`, `correction.v1`, `feedback.v1`, và hai đoạn `recast.immediate` / `recast.end` thay vào biến `{{recast_rule}}` của gia sư theo chế độ sửa lỗi). Biến `{{...}}` chưa được thay là lỗi (không gửi lời dặn dở dang). Mã phiên bản ghi vào `ai_turn.prompt_version` và `ai_feedback.prompt_version`. Sửa nội dung thì đặt phiên bản mới (`*.v2.txt`), không sửa tại chỗ. `PromptStoreTest` so sánh từng file với tài liệu thiết kế (khi tài liệu có mặt) để hai bên không lệch.
- **Ba việc:** đáp lời (`tutor.v1`: văn bản thường; kèm kịch bản, câu mở đầu và tối đa `pairup.ai.max-history-turns` (10) lượt gần nhất; tối đa `pairup.ai.tutor-max-words` (40) từ mỗi lời đáp), kiểm lỗi một câu (`correction.v1`: JSON; gửi kèm câu liền trước của gia sư; **câu dưới 3 từ không gọi AI**, ghi "không lỗi, độ tin cậy 0,9" theo đúng lời dặn, tiết kiệm hạn mức), nhận xét cuối buổi (`feedback.v1`: JSON; gửi kèm toàn bộ bản ghi hội thoại và các lỗi ngữ pháp đã tìm được). Hai việc JSON vẫn qua `CorrectionParser` và `AssessmentParser`: không tin mô hình. Lời người học luôn bọc trong thẻ dữ liệu `<learner_speech>` (bản ghi nhận xét trong `<transcript>`), các thẻ này bị gỡ khỏi chính lời người học để không ai đóng thẻ sớm; lời dặn nói rõ nội dung trong thẻ chỉ là DỮ LIỆU. Cờ `suspicious` của `PromptGuard` thêm câu cảnh báo vào lời dặn.
- **Nhận xét cuối buổi (`feedback.v1`) trả về:** `vocab_score` (0..100 hoặc `null`), `vocab_comment_vi`, `new_words` (≤ 5 đối tượng `{word, meaning_vi, example}`), `strengths_vi` (≤ 5), `recurring_errors` (≤ 3 đối tượng `{type, example, tip_vi}`), `suggestion_vi`. `vocab_score` và `suggestion_vi` bắt buộc có mặt; **`vocab_score = null` là hợp lệ**: AI cho rằng buổi quá ít nội dung để chấm từ vựng, buổi được ghi `INSUFFICIENT` (không có điểm) nhưng vẫn giữ nhận xét chữ. Điểm tổng vẫn do công thức cố định tính từ các chỉ số của server, AI chỉ cho điểm từ vựng và lời nhận xét.
- **Mô hình** (trong cấu hình, đổi không cần sửa code): `gemini-3.5-flash-lite` cho cả ba việc, dự phòng `gemini-3.1-flash-lite`. Số đo thật (11/2026): các mô hình "Flash" thường chỉ có **20 lượt/ngày** trên gói miễn phí và có lúc không trả lời, `gemini-2.5-flash-lite` đã bị gỡ (404); `gemini-3.5-flash-lite` chạy ổn, 1 đến 6 giây mỗi lượt.
- **Hạn mức gói miễn phí** (xem ở https://aistudio.google.com/rate-limit): mỗi mô hình 15 lượt/phút và 500 lượt/ngày, tính theo **dự án**, đặt lại lúc nửa đêm giờ Thái Bình Dương. Một buổi 10 lượt tốn khoảng 21 lượt gọi (10 đáp lời, 10 kiểm lỗi, 1 nhận xét), cộng 1 lượt cho bộ nhớ và tối đa 5 lượt cho gợi ý bằng AI (tối đa khoảng 27), nên cả hệ thống chỉ đủ khoảng 18 đến 20 buổi mỗi ngày và 2 đến 3 người luyện cùng lúc. Muốn hơn phải lên gói trả phí (nạp tối thiểu 5 USD).
- **Giữ cho không chạm trần** (`GeminiRateLimiter`): cửa sổ trượt `pairup.ai.llm.gemini.rpm` (12) lượt/phút mỗi mô hình, trong đó `low-priority-reserve` (4) lượt dành riêng cho đáp lời và nhận xét (kiểm lỗi chỉ dùng phần còn lại); ngân sách `daily-budget` (450) lượt/ngày mỗi mô hình, đếm bằng Redis. Hết chỗ thì chờ tối đa `chat-max-wait` (8 giây) rồi thử mô hình dự phòng.
- **Lỗi:** 429 theo phút, 429 theo ngày (khóa mô hình tới nửa đêm Thái Bình Dương, lượt sau bỏ qua ngay), 5xx, quá hạn, mạng, 404: thử mô hình dự phòng một lần (mỗi mô hình có hạn mức riêng). 400, 401, 403 (khóa sai, dự án chưa đủ điều kiện gói miễn phí): báo ngay, không thử lại. Hết cách thì `WorkRetry` thử lại, cuối cùng lượt `FAILED` và app nhận `ERROR`.
- **Máy chủ không có mạng IPv6 đến Google** (như một số mạng nhà): Java mặc định ưu tiên IPv4 nên thường không sao; Windows PowerShell 5.1 và một số công cụ thử IPv6 trước rồi treo. Dùng `curl.exe -4` khi thử bằng tay.
- **Quyền riêng tư (gói miễn phí):** Google được dùng nội dung gửi lên (lời người học, không kèm tên hay email) để cải thiện sản phẩm. Gói trả phí thì không. Cần ghi điều này vào chính sách quyền riêng tư của app.
- **Thử với khóa thật:** `GeminiLiveTest` mặc định TẮT. Bật: `mvnw test -Dtest=GeminiLiveTest -Dpairup.live.gemini=true` (cần `GEMINI_API_KEY`); tốn khoảng 7 lượt gọi và in kết quả ra màn hình để xem chất lượng.
- **Thử cả hệ thống đầu-cuối:** `GeminiEndToEndLiveTest` (mặc định TẮT) đi qua HTTP và WebSocket thật tới một backend đang chạy ở cổng 8080 với `AI_LLM_MODE=gemini` và `DEMO_SEED=true`: đăng nhập, mở buổi, 6 lượt nói, gợi ý, kết thúc, lấy nhận xét. Bật: `mvnw test -Dtest=GeminiEndToEndLiveTest -Dpairup.live.e2e=true`; tốn khoảng 15 lượt gọi. Số đo (18/11/2026, gói miễn phí, `gemini-3.5-flash-lite`): ACK 17-25 ms; lời đáp đầy đủ của gia sư 1,3 đến 5,4 giây mỗi lượt (trung bình khoảng 4 giây); nhận xét cuối buổi sau khoảng 8 giây. Khi người học nói dày, thẻ sửa lỗi (ưu tiên thấp) có thể đến muộn vì chờ cửa sổ giới hạn tốc độ; worker nhận xét chờ tối đa 20 giây cho các thẻ còn thiếu.
- **Điều chưa hoàn hảo đã biết:** một thẻ sửa lỗi có thể gộp hai lỗi (mạo từ và thì) vào một giải thích. (Đã sửa: mô hình để câu ví dụ trong `meaning_vi` của từ mới và bỏ trống `example`: lược đồ JSON nay bắt buộc đủ `word`, `meaning_vi`, `example` kèm mô tả "tiếng Việt" và "câu ví dụ tiếng Anh", và `AssessmentParser` chuyển một `meaning_vi` từ 4 từ trở lên không có chữ cái tiếng Việt nào sang `example` nếu nó trống.) Cổng "40 từ hoặc 60 giây" làm buổi role-play ngắn ra `INSUFFICIENT`.
- **Truyền luồng đã làm** (`:streamGenerateContent?alt=sse`, `GeminiLlmClient.replyStream`): chỉ cho lời đáp của gia sư. Luồng đọc ở một luồng nền đẩy từng dòng `data: {...}` vào hàng đợi, luồng gọi lấy dòng có hạn chót nên `chat-timeout` (25 giây) tính cho CẢ lượt, kể cả khi mô hình treo giữa chừng. Đã báo chữ rồi thì KHÔNG đổi sang mô hình dự phòng (sẽ nối hai lời đáp); lỗi trước khi có chữ thì vẫn dùng dự phòng như thường. Số đo thật (18/11/2026, `gemini-3.5-flash-lite`, lời đáp ngắn khoảng 30 token): đoạn chữ đầu về sau khoảng 0,75 giây và cả luồng xong sau khoảng 0,9 giây: Gemini gửi vài đoạn lớn gần như cùng lúc, nên với lời đáp ngắn lợi ích chỉ khoảng 0,1 giây; truyền luồng có lợi nhiều hơn khi lời đáp dài hoặc mô hình chậm. Gemini luôn tính tổng số lượt gọi như cũ (không tốn thêm hạn mức).
- **Chưa làm:** gộp đáp lời và kiểm lỗi vào một lượt gọi nếu cần tiết kiệm hạn mức.

## 11. Gợi ý bằng AI (`hint.v1`) và bộ nhớ gia sư (`memory.v1`)

Mã: `ai/hint/` (`AiHintService`, `HintParser`), `ai/memory/MemoryParser`, `ai/worker/AiMemoryWorker`, `ai/service/AiMemoryService`, `ai/controller/AiMemoryController`. Lời dặn: `resources/ai/prompts/hint.v1.txt` và `memory.v1.txt` (nguyên văn từ `PairUp-v2-Prompts.md`, có `PromptStoreTest` so sánh). Migration `V25`: `ai_session.hint_count`, `ai_memory.last_session_id`.

**Gợi ý "Tôi nên nói gì?"** (`/app/ai/hint`, giao thức: `websocket.md` mục 15):
- `AiConversationService.hintContext` (một giao dịch): kiểm tra buổi (của mình, còn `ACTIVE`), tăng `ai_session.hint_count` bằng một câu `UPDATE ... WHERE hint_count < :max` (nguyên tử: hai lần bấm cùng lúc không vượt được `pairup.ai.max-hints-per-session`, mặc định 5) và trả bối cảnh: trình độ, tên tình huống, câu gia sư gần nhất (hoặc câu mở đầu của kịch bản), mẫu câu của kịch bản chưa dùng.
- `AiHintService` chạy ở luồng nền riêng (hàng chờ 50, quá tải thì chạy ngay ở luồng gọi): nếu còn lượt thì gọi `LlmClient.suggest` (ưu tiên CAO, nhiệt độ 0,5, quá hạn tối đa 15 giây), kiểm tra bằng `HintParser`; **sai định dạng thì gọi lại một lần**, lỗi hệ thống thì không thử lại (người học đang chờ). Mọi trường hợp không dùng được AI (hết lượt, AI lỗi, hết hạn mức, sai định dạng hai lần) rơi về mẫu câu của kịch bản (`source = SCENARIO`): không bao giờ báo lỗi chỉ vì AI không gợi ý được. Gợi ý không đi qua RabbitMQ (không cần giao "ít nhất một lần": người học bấm lại được).
- `HintParser`: 1 đến 5 gợi ý, giữ 3 đầu, bỏ trùng (không phân biệt hoa thường); `text` bắt buộc (≤ 200 ký tự), `note_vi` tùy chọn (≤ 120 ký tự). `note_vi` phải tiếng Việt CÓ DẤU (lược đồ JSON dặn: thử thật cho thấy không dặn thì mô hình bỏ dấu).
- `pairup.ai.hint-max-words` (mặc định 15): số từ tối đa mỗi câu gợi ý (biến `{{max_words}}` của `hint.v1`).

**Bộ nhớ gia sư** (`memory.v1`), việc nền sau mỗi buổi có điểm:
- `AiFeedbackWorker` xếp việc `ai.memory {sessionId}` qua hộp thư đi (`AiMemoryService.schedule`) sau khi ghi nhận xét `OK` và đánh giá nâng trình độ.
- `AiMemoryWorker`: bỏ qua im lặng buổi đã xóa, buổi không có nhận xét `OK`, người dùng đã TẮT "Cho AI nhớ buổi trước" (`user_preference.ai_memory_enabled`, mặc định bật nếu chưa có dòng cài đặt), và buổi đã gộp rồi (`ai_memory.last_session_id`, vì RabbitMQ có thể giao trùng); buổi không tồn tại vào thư chết. Gửi AI: bộ nhớ cũ, nhận xét của buổi (bỏ danh sách lỗi chi tiết) và tối đa 15 lỗi ngữ pháp (câu người học qua `PromptGuard`). Câu trả lời qua `MemoryParser`: `summary` bắt buộc (≤ 150 từ và 1200 ký tự: lời dặn xin dưới 120 từ, chừa dung sai), `frequent_errors` ≤ 5, `vocab_to_review` ≤ 8, `interests` ≤ 5; **email hoặc số điện thoại ở bất cứ trường nào thì từ chối cả bản** (lớp bảo vệ riêng tư thứ hai ngoài lời dặn cấm lưu thông tin cá nhân). Sai định dạng thì gọi lại một lần, vẫn sai thì GIỮ NGUYÊN bộ nhớ cũ (không phải lỗi hệ thống). Lỗi hệ thống: `WorkRetry` thử 3 lần rồi vào `ai.memory.dlq`.
- Ghi bằng `INSERT ... ON CONFLICT (user_id) DO UPDATE ... WHERE last_session_id IS DISTINCT FROM ...` nên ghi lặp lại an toàn.
- **Dùng bộ nhớ:** `AiChatWorker.loadContext` đọc `ai_memory.summary` (chỉ khi người dùng còn bật bộ nhớ) vào `ChatContext.memorySummary`; `GeminiPrompts` thay vào `{{memory_summary}}` của `tutor.v1` (bỏ xuống dòng; chưa có hoặc đã tắt thì ghi `(none yet)`). Người dùng tắt bộ nhớ thì dữ liệu cũ vẫn còn trong CSDL nhưng không được dùng, tới khi họ xóa.
- **Quyền riêng tư:** `GET /api/ai/memory` (xem; chưa có thì `summary` và `updatedAt` là `null`, danh sách rỗng) và `DELETE /api/ai/memory` (xóa, 204, lặp lại an toàn). Xóa tài khoản xóa luôn bộ nhớ (`ON DELETE CASCADE`). Bộ nhớ chỉ là tóm tắt văn bản gắn vào lời dặn, không phải RAG.
- Tốn thêm 1 lượt gọi mô hình mỗi buổi có điểm (ưu tiên THẤP, như kiểm lỗi).

**Nhật ký gọi mô hình của gợi ý và bộ nhớ** (`ai/service/AiCallLog`, bảng `ai_call_log`, V27): gợi ý và bộ nhớ không có chỗ ghi số đo như lời đáp (`ai_turn`) hay nhận xét (`ai_feedback`), nên mỗi LƯỢT GỌI mô hình ghi một dòng `{kind HINT|MEMORY, outcome OK|INVALID|ERROR|LIMIT, provider, model_name, prompt_version, latency_ms}`: `INVALID` là AI trả sai định dạng, `ERROR` là mô hình lỗi, hết hạn mức hoặc quá hạn (mỗi lần `WorkRetry` thử lại một dòng), `LIMIT` (chỉ gợi ý) là xin gợi ý khi buổi đã hết lượt dùng AI nên không gọi mô hình. **Không ghi người dùng, buổi hay nội dung.** Ghi lỗi chỉ ghi log, không làm hỏng việc chính. Dòng quá `pairup.ai.call-log-retention` (90 ngày) bị xóa mỗi 6 giờ. Trang "Gia sư AI" của admin đọc bảng này (`hints`, `memory` của `GET /api/admin/metrics/ai`).

## 12. Worker chấm điểm báo cáo (`report.triage`)

Mã: `report/triage/` (`ReportTriageWorker`, `HttpMlClient`, `TriageVerdict`, `MlSettings`). Mô hình, API và số liệu: `docs/ml-service.md`.

- **Xếp việc:** `ReportService.create`, khi báo cáo theo CUỘC TRÒ CHUYỆN được tạo mới và `pairup.ml.mode=http`: đặt `ai_status = PENDING` và `outbox.enqueue(report.triage, {"reportId": id})` trong cùng giao dịch. Báo cáo theo buổi ghép cặp (không có chat chữ) và `mode=off` không xếp việc (`ai_status` giữ `NONE`). Báo cáo lặp lại (409) không xếp thêm.
- **Worker** (`pairup.ml.listener-enabled`, mặc định bật khi `mode=http`): lấy tối đa `pairup.ml.max-messages` (200) tin gần nhất của cuộc trò chuyện đến lúc báo cáo, chỉ tin CHỮ của NGƯỜI BỊ BÁO CÁO (tin đã sửa thì gồm cả bản gốc), gọi `POST {pairup.ml.base-url}/classify`, gộp thành `ai_label`, `ai_score` (điểm cao nhất), `ai_reason` và ghi `ai_status = DONE`. Không có tin chữ để chấm: `NONE` kèm lý do, không gọi ml-service.
- **Lỗi không chặn báo cáo:** báo cáo vẫn `PENDING` trong hàng chờ của admin. ml-service lỗi, quá hạn hay trả sai: `WorkRetry` thử 3 lần, hết lần thì việc vào `report.triage.dlq` và `ai_status = FAILED`. Báo cáo không tồn tại hoặc việc sai nội dung vào thư chết ngay. Tin trùng an toàn: báo cáo đã `DONE` thì bỏ qua, và câu `UPDATE` chỉ chạy khi chưa `DONE`.
- **Chấm lại báo cáo FAILED:** `POST /api/admin/reports/{id}/retriage` (một báo cáo FAILED hoặc NONE nhắm vào cuộc trò chuyện) và `POST /api/admin/reports/retriage-failed` (mọi báo cáo FAILED, tối đa 200 mỗi lần, rồi dọn `report.triage.dlq`), đều có nút trên web admin. Trạng thái trong CSDL mới là sự thật: báo cáo được đặt lại `PENDING` bằng một câu `UPDATE` có điều kiện (hai admin cùng bấm thì một người thắng) và việc `report.triage` mới được xếp qua hộp thư đi trong cùng giao dịch; việc cũ ở hàng thư chết không dùng lại. Nút chấm lại một báo cáo không dọn hàng thư chết, chỉ nút chấm lại tất cả dọn. Lỗi `409`: `ML_DISABLED` (mode=off), `NO_TEXT_TO_SCORE` (báo cáo theo buổi gọi tiếng), `AI_NOT_RETRIABLE` (đã chấm xong hoặc đang chờ). Trang Hệ thống của admin (`GET /api/admin/metrics/system`, trường `queues`) hiện số việc đang chờ và số việc ở hàng thư chết của mọi hàng đợi (hỏi RabbitMQ qua AMQP, không cần cổng quản trị).
- Nội dung tin chat chỉ đi tới `ml-service` trong mạng Docker nội bộ, không ra Internet (khác Gemini).
