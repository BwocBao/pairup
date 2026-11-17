-- Buổi luyện nào làm người dùng được tự nâng trình độ thì ghi lại ngay trên bản nhận xét của buổi đó, để app hiện popup chúc mừng ("B1 → B2")
-- khi lấy nhận xét sau buổi luyện. Cả hai cột cùng null (không nâng) hoặc cùng có giá trị (có nâng). Ghi cùng giao dịch với việc nâng.
ALTER TABLE ai_feedback
    ADD COLUMN level_up_from VARCHAR(2),
    ADD COLUMN level_up_to   VARCHAR(2),
    ADD CONSTRAINT ck_ai_feedback_level_up CHECK ((level_up_from IS NULL) = (level_up_to IS NULL));
