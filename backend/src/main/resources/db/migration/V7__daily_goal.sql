-- Chức năng "Mục tiêu hôm nay": nhật ký các buổi luyện, tổng hợp theo ngày, và chuỗi ngày luyện liên tiếp.
-- Mọi "ngày" ở đây là ngày theo giờ Việt Nam (Asia/Ho_Chi_Minh), do ứng dụng tính (xem GoalCalendar), CSDL chỉ lưu DATE.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V8__...

-- Chuỗi ngày: ba cột trên bảng users (chỉ cập nhật bằng câu UPDATE riêng trong PracticeService, Hibernate không ghi đè).
--   streak_current  chuỗi hiện tại tính đến last_goal_date (muốn biết chuỗi còn sống không thì xem GoalService.today)
--   streak_best     chuỗi dài nhất từ trước tới nay (kỷ lục)
--   last_goal_date  ngày gần nhất đã đạt mục tiêu
ALTER TABLE users
    ADD COLUMN streak_current INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN streak_best    INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN last_goal_date DATE;

-- Tổng hợp theo ngày: đúng MỘT dòng cho mỗi người mỗi ngày có luyện (hoặc có đổi mục tiêu trong ngày).
-- goal_minutes là mục tiêu ĐÃ KHÓA của ngày đó: dòng được tạo lần đầu trong ngày với mục tiêu lúc đó, nên đổi mục tiêu giữa ngày
-- chỉ có hiệu lực từ ngày mai ("Mục tiêu mới được áp dụng vào ngày mai"), và chuỗi các ngày cũ không bị đổi theo.
CREATE TABLE daily_activity (
    user_id         BIGINT   NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    activity_date   DATE     NOT NULL,
    goal_minutes    INTEGER  NOT NULL,
    seconds_ai      INTEGER  NOT NULL DEFAULT 0,   -- tổng giây luyện với gia sư AI
    seconds_human   INTEGER  NOT NULL DEFAULT 0,   -- tổng giây luyện với người (ghép cặp hoặc gọi bạn)
    sessions_ai     INTEGER  NOT NULL DEFAULT 0,
    sessions_human  INTEGER  NOT NULL DEFAULT 0,
    goal_reached    BOOLEAN  NOT NULL DEFAULT FALSE,   -- đã đạt mục tiêu của ngày này (chỉ chuyển false -> true một lần)
    PRIMARY KEY (user_id, activity_date),
    CONSTRAINT ck_daily_goal_minutes CHECK (goal_minutes IN (5, 10, 15, 30))
);

-- Nhật ký từng buổi luyện đã kết thúc (danh sách chi tiết trong màn Mục tiêu hôm nay).
--   kind = AI    : có topic (tên chủ đề), không có peer_id
--   kind = HUMAN : có peer_id (người luyện cùng), không có topic. peer_id tự về NULL nếu người kia xóa tài khoản
-- source_ref là mã buổi gốc (mã phiên AI, mã cuộc gọi...), duy nhất theo từng người: ghi lại cùng một buổi hai lần không cộng phút hai lần.
CREATE TABLE practice_log (
    id                BIGSERIAL    PRIMARY KEY,
    user_id           BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    activity_date     DATE         NOT NULL,
    kind              VARCHAR(5)   NOT NULL,
    topic             VARCHAR(100),
    peer_id           BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    duration_seconds  INTEGER      NOT NULL,
    started_at        TIMESTAMPTZ  NOT NULL,
    ended_at          TIMESTAMPTZ  NOT NULL,
    source_ref        VARCHAR(64)  NOT NULL,
    CONSTRAINT ck_practice_kind CHECK (kind IN ('AI', 'HUMAN')),
    CONSTRAINT ck_practice_duration CHECK (duration_seconds > 0),
    CONSTRAINT uq_practice_source UNIQUE (user_id, source_ref)
);

CREATE INDEX ix_practice_user_day ON practice_log (user_id, activity_date, started_at DESC);
