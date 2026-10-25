-- Ảnh đại diện: chỉ lưu đường dẫn (URL) ảnh trên Cloudinary. NULL = chưa có ảnh (app hiện ảnh mặc định).
-- Ảnh nằm ở Cloudinary dưới tên cố định theo id người dùng (xem CloudinaryImageStorage), nên không cần cột riêng cho tên ảnh.
ALTER TABLE users ADD COLUMN avatar_url VARCHAR(255);
