-- Cuộc trò chuyện do GHÉP CẶP tạo ra ngay lúc hai người được ghép (để nhắn tin được ngay trong lúc gọi, cùng một khung chat với chat riêng).
-- Cuộc trò chuyện loại này bị ẨN khỏi danh sách Tin nhắn cho tới khi có tin đầu tiên, hoặc hai người thành bạn, hoặc đang trong một buổi ghép:
-- bấm Next liên tục không để lại một đống cuộc trò chuyện rỗng với người lạ. Cuộc trò chuyện tạo theo cách khác (false) luôn hiện như cũ.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V12__...

ALTER TABLE conversation
    ADD COLUMN from_match BOOLEAN NOT NULL DEFAULT FALSE;
