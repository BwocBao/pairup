package com.pairup.common.storage;

/** Lưu hoặc xóa ảnh thất bại (mạng, sai khóa, hết hạn mức...). Người gọi quyết định báo gì cho người dùng. */
public class ImageStorageException extends RuntimeException {

    public ImageStorageException(String message, Throwable cause) {
        super(message, cause);
    }

    public ImageStorageException(String message) {
        super(message);
    }
}
