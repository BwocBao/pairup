-- Chấm điểm độc hại cho báo cáo (ReportTriageWorker): lưu thêm SỐ TIN đã chấm và SỐ TIN bị coi là độc hại của mỗi báo cáo,
-- để trang Tổng quan của web admin tính được "tỉ lệ tin bị chấm độc hại" (ai_label và ai_score chỉ là kết luận gộp của cả báo cáo).
-- NULL = báo cáo chưa được chấm xong (NONE, PENDING, FAILED) hoặc được chấm trước khi có hai cột này.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V29__...
ALTER TABLE report
    ADD COLUMN ai_messages_scored INTEGER,
    ADD COLUMN ai_messages_toxic  INTEGER,
    ADD CONSTRAINT ck_report_ai_counts CHECK (
        (ai_messages_scored IS NULL AND ai_messages_toxic IS NULL)
        OR (ai_messages_scored >= 0 AND ai_messages_toxic >= 0 AND ai_messages_toxic <= ai_messages_scored));
