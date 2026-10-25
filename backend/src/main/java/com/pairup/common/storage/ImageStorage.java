package com.pairup.common.storage;

/**
 * INTERFACE LƯU TRỮ ẢNH (Áp dụng Dependency Inversion & Strategy Pattern)
 * TẠI SAO PHẢI CÓ INTERFACE NÀY?
 * - Giảm sự phụ thuộc (Decoupling): Service gọi lưu ảnh không cần biết ảnh đang được lưu
 *   ở ổ cứng local, AWS S3, hay Cloudinary. Giúp đổi nền tảng dễ dàng mà không sửa logic lõi.
 * - Hỗ trợ Testing: Khi viết Unit Test, ta có thể dễ dàng chèn một "MockStorage" (giả lập)
 *   vào thay vì phải gọi mạng thật làm chậm quá trình test.
 * CHIẾN LƯỢC ĐẶT TÊN:
 * Dùng tên CỐ ĐỊNH (theo user ID) thay vì UUID ngẫu nhiên. Điều này giúp Cloudinary
 * luôn GHI ĐÈ ảnh cũ khi tải ảnh mới, triệt tiêu hoàn toàn rác hệ thống (ảnh mồ côi).
 */
public interface ImageStorage {
    String upload(String name, byte[] jpeg);
    void delete(String name);
}