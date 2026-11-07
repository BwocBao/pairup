-- CHAT: sửa tin, thu hồi (xóa) tin và gửi ảnh. Thêm cột vào direct_message, không đổi dữ liệu cũ (mọi tin cũ là TEXT, chưa sửa, chưa xóa).
--
-- type:             TEXT (tin chữ) hoặc IMAGE (tin ảnh: content để rỗng, ảnh nằm ở image_url).
-- image_url:        đường dẫn ảnh trên kho ảnh (Cloudinary); app tải ảnh trực tiếp từ đây. image_name là tên logic trong kho ảnh, để xóa ảnh khi thu hồi tin.
-- edited_at:        lúc sửa gần nhất; NULL = chưa sửa. original_content: nội dung trước LẦN SỬA ĐẦU TIÊN (chỉ admin đọc, để xem bằng chứng khi có báo cáo;
--                   người dùng chỉ thấy bản mới nhất). Sửa nhiều lần thì giữ nguyên bản gốc, không giữ các bản giữa.
-- deleted_at:       lúc người gửi thu hồi; NULL = còn. Người dùng không còn thấy nội dung. Thu hồi xóa thật nội dung và ảnh TRỪ KHI người kia đã báo cáo người gửi
--                   (khi đó giữ lại, ẩn khỏi người dùng, để admin còn bằng chứng; xem MessageService.delete).
ALTER TABLE direct_message
    ADD COLUMN type             VARCHAR(8)    NOT NULL DEFAULT 'TEXT',
    ADD COLUMN image_url        VARCHAR(255),
    ADD COLUMN image_name       VARCHAR(100),
    ADD COLUMN edited_at        TIMESTAMPTZ,
    ADD COLUMN original_content VARCHAR(1000),
    ADD COLUMN deleted_at       TIMESTAMPTZ,
    ADD CONSTRAINT ck_direct_message_type CHECK (type IN ('TEXT', 'IMAGE'));

-- Tin ảnh còn nguyên thì phải có ảnh (đã thu hồi và xóa thật thì không còn); tin chữ không có ảnh.
ALTER TABLE direct_message
    ADD CONSTRAINT ck_direct_message_image CHECK (
        (type = 'TEXT' AND image_url IS NULL AND image_name IS NULL)
        OR (type = 'IMAGE' AND (deleted_at IS NOT NULL OR (image_url IS NOT NULL AND image_name IS NOT NULL))));

-- Số tin chưa đọc không tính tin đã thu hồi: thay chỉ mục từng phần cũ bằng chỉ mục chỉ gồm tin chưa đọc VÀ chưa thu hồi.
DROP INDEX idx_direct_message_unread;
CREATE INDEX idx_direct_message_unread ON direct_message (conversation_id) WHERE read_at IS NULL AND deleted_at IS NULL;
