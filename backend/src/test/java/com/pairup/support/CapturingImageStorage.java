package com.pairup.support;

import com.pairup.common.storage.ImageStorage;
import com.pairup.common.storage.ImageStorageException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thay cho Cloudinary trong test: giữ ảnh trong bộ nhớ, ghi lại mọi lần gọi, và có công tắc giả lập Cloudinary lỗi.
 * URL trả về có số phiên bản tăng dần giống Cloudinary thật (mỗi lần ghi đè URL khác đi).
 */
public class CapturingImageStorage implements ImageStorage {

    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final List<String> uploads = new CopyOnWriteArrayList<>();
    private final List<String> deletes = new CopyOnWriteArrayList<>();
    private final AtomicInteger version = new AtomicInteger();
    private volatile boolean failing;

    @Override
    public String upload(String name, byte[] jpeg) {
        if (failing) {
            throw new ImageStorageException("Cloudinary lỗi (giả lập trong test)");
        }
        files.put(name, jpeg);
        uploads.add(name);
        return "https://img.test/v" + version.incrementAndGet() + "/" + name + ".jpg";
    }

    @Override
    public void delete(String name) {
        if (failing) {
            throw new ImageStorageException("Cloudinary lỗi (giả lập trong test)");
        }
        files.remove(name);
        deletes.add(name);
    }

    public void setFailing(boolean failing) {
        this.failing = failing;
    }

    public void clear() {
        files.clear();
        uploads.clear();
        deletes.clear();
        failing = false;
    }

    /** Ảnh hiện đang lưu dưới tên này (null nếu không có). */
    public byte[] get(String name) {
        return files.get(name);
    }

    public int storedCount() {
        return files.size();
    }

    public List<String> uploads() {
        return new ArrayList<>(uploads);
    }

    public List<String> deletes() {
        return new ArrayList<>(deletes);
    }
}
