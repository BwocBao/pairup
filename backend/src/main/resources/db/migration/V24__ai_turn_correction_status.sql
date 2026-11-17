-- Thẻ sửa lỗi của từng lượt do worker ai.correction ghi SAU khi lượt được lưu (chạy song song với việc gia sư đáp).
-- correction_status cho biết thẻ đã xong chưa: PENDING (đang chờ worker) | DONE (xong; thẻ có thể là "không có lỗi" hoặc không có thẻ nếu AI trả sai định dạng) | FAILED (worker hết lần thử).
-- Các dòng đã có từ trước đều là DONE (không có gì đang chờ). Worker nhận xét cuối buổi chờ các lượt PENDING xong rồi mới chấm điểm.
ALTER TABLE ai_turn
    ADD COLUMN correction_status VARCHAR(8) NOT NULL DEFAULT 'DONE',
    ADD CONSTRAINT ck_ai_turn_correction_status CHECK (correction_status IN ('PENDING', 'DONE', 'FAILED'));

CREATE INDEX ix_ai_turn_correction_pending ON ai_turn (session_id) WHERE correction_status = 'PENDING';

-- Người học bấm "Ngắt": lượt đang chờ gia sư đáp được hủy (CANCELLED), lời đáp muộn của worker bị bỏ, người học nói tiếp ngay được. Lời người học vẫn còn và vẫn tính điểm.
-- Giá trị mới "CANCELLED" dài 9 ký tự nên nới cột (V23 đặt VARCHAR(8)) cùng lúc mở rộng ràng buộc.
ALTER TABLE ai_turn DROP CONSTRAINT ck_ai_turn_reply_status;
ALTER TABLE ai_turn ALTER COLUMN reply_status TYPE VARCHAR(10);
ALTER TABLE ai_turn ADD CONSTRAINT ck_ai_turn_reply_status CHECK (reply_status IN ('PENDING', 'DONE', 'FAILED', 'CANCELLED'));
