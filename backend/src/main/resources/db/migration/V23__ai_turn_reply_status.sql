-- Lượt nói được lưu NGAY khi người học nói (trước khi AI đáp), nên lời người học không mất dù AI lỗi và vẫn tính vào điểm.
-- reply_status cho biết AI đã đáp lượt đó chưa: PENDING (đang chờ AI) | DONE (đã có lời đáp) | FAILED (AI lỗi sau khi thử lại, không có lời đáp).
-- Các dòng đã có từ trước (do worker cũ ghi cùng lúc với lời đáp) đều là DONE.
ALTER TABLE ai_turn
    ADD COLUMN reply_status VARCHAR(8) NOT NULL DEFAULT 'DONE',
    ADD CONSTRAINT ck_ai_turn_reply_status CHECK (reply_status IN ('PENDING', 'DONE', 'FAILED'));

-- Tìm lượt đang chờ của một buổi (mỗi buổi chỉ cho một lượt chờ AI tại một thời điểm).
CREATE INDEX ix_ai_turn_pending ON ai_turn (session_id) WHERE reply_status = 'PENDING';
