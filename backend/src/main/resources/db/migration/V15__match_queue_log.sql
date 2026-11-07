-- NHẬT KÝ HÀNG ĐỢI GHÉP CẶP: mỗi lần một người rời hàng đợi ghi đúng một dòng (vào lúc nào, ra lúc nào, ra vì sao).
-- Bảng match_queue chỉ giữ người ĐANG chờ và xóa dòng khi họ rời đi, nên không tính được "chờ bao lâu" hay "bao nhiêu người hủy".
-- Bảng này giữ lại để web admin đo thời gian chờ ghép (trung bình, p95) và tỉ lệ hủy tìm (xem /api/admin/metrics/matching).
--
-- outcome: MATCHED (được ghép với người khác), CANCELLED (tự bấm hủy tìm), DISCONNECTED (mất kết nối quá lâu khi đang chờ,
--          bị server rút khỏi hàng đợi), BANNED (bị admin khóa khi đang chờ).
-- user_id: xóa tài khoản thì giữ dòng nhưng bỏ tên (SET NULL) để số liệu thống kê không thay đổi theo việc người dùng xóa tài khoản.
-- Người đang chờ mà bị xóa tài khoản (match_queue xóa theo CASCADE) thì không có dòng nhật ký: lượt đó không rõ kết cục.
CREATE TABLE match_queue_log (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    enqueued_at TIMESTAMPTZ  NOT NULL,
    left_at     TIMESTAMPTZ  NOT NULL,
    outcome     VARCHAR(12)  NOT NULL,
    CONSTRAINT ck_match_queue_log_outcome CHECK (outcome IN ('MATCHED', 'CANCELLED', 'DISCONNECTED', 'BANNED'))
);

-- Mọi truy vấn số liệu đều lọc theo "đã rời trong N ngày gần đây".
CREATE INDEX idx_match_queue_log_left ON match_queue_log (left_at);
