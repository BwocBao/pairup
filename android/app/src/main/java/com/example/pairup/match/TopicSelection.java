package com.example.pairup.match;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Các chủ đề người dùng đang chọn ở màn Luyện với người: tối đa {@link #MAX} (giới hạn của server), không trùng, và chỉ là các chủ đề đang có trong danh sách server trả về
 * (admin có thể ẩn chủ đề bất cứ lúc nào). Lớp thuần (không dùng Android) để kiểm thử trên JVM.
 */
public final class TopicSelection {

    /** Tối đa bấy nhiêu chủ đề mỗi lần chọn (khớp {@code MatchTopics.MAX_PER_USER} của backend). */
    public static final int MAX = 5;

    /** Kết quả của một lần bấm chip chủ đề. */
    public enum Toggle { ADDED, REMOVED, LIMIT_REACHED }

    private final LinkedHashSet<String> selected = new LinkedHashSet<>();

    /** Bấm chip: đang chọn thì bỏ chọn; chưa chọn thì thêm, trừ khi đã đủ {@link #MAX}. */
    @NonNull
    public Toggle toggle(@NonNull String code) {
        if (selected.remove(code)) {
            return Toggle.REMOVED;
        }
        if (selected.size() >= MAX) {
            return Toggle.LIMIT_REACHED;
        }
        selected.add(code);
        return Toggle.ADDED;
    }

    public boolean isSelected(@NonNull String code) {
        return selected.contains(code);
    }

    /**
     * Đặt lại theo bộ lọc đã lưu trên server: chỉ giữ mã có trong {@code available} (chủ đề đã ẩn hoặc không còn thì bỏ), bỏ trùng, và dừng ở {@link #MAX}.
     * {@code saved} null (server chưa trả) thì thành rỗng.
     */
    public void restore(Collection<String> saved, @NonNull Collection<String> available) {
        selected.clear();
        if (saved == null) {
            return;
        }
        for (String code : saved) {
            if (code != null && available.contains(code) && selected.size() < MAX) {
                selected.add(code);
            }
        }
    }

    /** Bỏ những mã không còn trong {@code available} (danh sách chủ đề vừa tải lại). */
    public void retainOnly(@NonNull Collection<String> available) {
        selected.retainAll(available);
    }

    /** Các chủ đề đã chọn theo THỨ TỰ HIỂN THỊ ({@code displayOrder}), để gửi lên server và hiện tóm tắt cố định. */
    @NonNull
    public List<String> inOrder(@NonNull Collection<String> displayOrder) {
        List<String> result = new ArrayList<>();
        for (String code : displayOrder) {
            if (selected.contains(code)) {
                result.add(code);
            }
        }
        return result;
    }

    public int size() {
        return selected.size();
    }
}
