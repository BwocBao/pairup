-- Gợi ý "Tôi nên nói gì?" do AI nghĩ (hint.v1) tốn một lượt gọi mô hình mỗi lần bấm, nên đếm số lần đã dùng AI trong buổi để giới hạn (hết thì trả mẫu câu có sẵn của kịch bản).
ALTER TABLE ai_session ADD COLUMN hint_count SMALLINT NOT NULL DEFAULT 0;

-- Bộ nhớ gia sư (memory.v1): ghi lại buổi nào đã được gộp vào bộ nhớ gần nhất để tin RabbitMQ giao lặp không làm AI gộp lại một buổi hai lần.
ALTER TABLE ai_memory ADD COLUMN last_session_id UUID;
