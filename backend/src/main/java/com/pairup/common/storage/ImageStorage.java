package com.pairup.common.storage;

/**
 * Nơi lưu ảnh do người dùng tải lên. Tách thành interface để đổi nơi lưu mà không sửa nơi dùng:
 * CloudinaryImageStorage lưu lên Cloudinary (thật), DisabledImageStorage báo "chưa cấu hình" (mặc định, để app
 * vẫn chạy được khi chưa có tài khoản Cloudinary). Test dùng một bản giả giữ ảnh trong bộ nhớ.
 * Cách nào được dùng do thuộc tính pairup.storage.mode quyết định (cloudinary hoặc none).
 *
 * "name" là tên logic của ảnh, ví dụ "avatars/42". Mỗi nơi lưu tự ghép thêm thư mục gốc của môi trường.
 * Dùng tên CỐ ĐỊNH (theo id người dùng) nên tải ảnh mới là GHI ĐÈ ảnh cũ, không bao giờ để lại ảnh mồ côi.
 */
public interface ImageStorage {

    /** Lưu ảnh JPEG (ghi đè nếu đã có), trả về đường dẫn https công khai của ảnh. Lỗi thì ném ImageStorageException. */
    String upload(String name, byte[] jpeg);

    /** Xóa ảnh. Ảnh không tồn tại cũng coi là thành công. Lỗi thật sự thì ném ImageStorageException. */
    void delete(String name);
}
