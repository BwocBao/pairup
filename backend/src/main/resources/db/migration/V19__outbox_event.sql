-- Hộp thư đi (transactional outbox): mọi việc nền gửi sang RabbitMQ đều được GHI VÀO ĐÂY, cùng giao dịch với dữ liệu nghiệp vụ.
--
-- Vì sao không gửi thẳng sang RabbitMQ: nếu vừa lưu dữ liệu vừa gửi tin thì hai việc đó không thể cùng thành công hoặc cùng thất bại
-- (lưu xong mà RabbitMQ đang chết thì việc bị mất; gửi xong mà giao dịch lùi lại thì có việc cho dữ liệu không tồn tại). Ghi một dòng
-- vào bảng này trong CÙNG giao dịch thì dòng đó chỉ tồn tại khi dữ liệu nghiệp vụ đã được lưu. Sau khi commit, server gửi ngay; nếu
-- gửi lỗi (hoặc server sập giữa chừng) thì việc nền định kỳ OutboxRelay gửi bù. Kết quả là "ít nhất một lần": có thể trùng, nên nơi
-- nhận phải xử lý lặp lại an toàn (xem docs/messaging.md).
--
-- status: PENDING (chưa gửi hoặc đang chờ gửi lại) -> SENT (RabbitMQ đã xác nhận). Không có trạng thái "bỏ cuộc": RabbitMQ chết lâu cũng
-- không được làm mất việc, nên gửi lỗi chỉ lùi dần giờ gửi lại (tối đa 60 giây một lần); attempts và last_error cho người vận hành thấy dòng nào kẹt.
CREATE TABLE outbox_event (
    id              BIGSERIAL PRIMARY KEY,
    event_id        UUID         NOT NULL UNIQUE,                    -- gửi kèm làm messageId; nơi nhận dùng để nhận ra tin trùng
    routing_key     VARCHAR(60)  NOT NULL,                           -- tên hàng đợi đích (ai.chat, report.triage...)
    payload         TEXT         NOT NULL,                           -- nội dung JSON
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    attempts        INT          NOT NULL DEFAULT 0,                 -- số lần gửi đã thất bại
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),             -- chưa tới giờ này thì chưa gửi lại (lùi dần sau mỗi lần lỗi)
    last_error      VARCHAR(300),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at         TIMESTAMPTZ,
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'SENT'))
);

-- Việc gửi bù chỉ quét các dòng chưa gửi, theo thứ tự cũ trước.
CREATE INDEX ix_outbox_pending ON outbox_event (next_attempt_at, id) WHERE status = 'PENDING';
-- Việc dọn dòng đã gửi (giữ ít ngày để tra cứu) quét theo thời điểm gửi.
CREATE INDEX ix_outbox_sent ON outbox_event (sent_at) WHERE status = 'SENT';
