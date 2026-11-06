package com.pairup.progress.service;

import com.pairup.common.error.ApiException;
import com.pairup.progress.dto.LevelHistoryEntryResponse;
import com.pairup.progress.dto.LevelHistoryResponse;
import com.pairup.progress.entity.LevelHistory;
import com.pairup.progress.repository.LevelHistoryRepository;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hành trình trình độ: ghi bước đầu tiên lúc đăng ký và đọc lại cho màn Tiến bộ. Người dùng không tự đổi trình độ; các bước AUTO sẽ do cơ chế
 * tự nâng thêm vào (làm cùng gia sư AI, vì điều kiện thứ ba là điểm do AI chấm).
 */
@Service
public class LevelHistoryService {

    private final LevelHistoryRepository history;
    private final UserRepository users;

    public LevelHistoryService(LevelHistoryRepository history, UserRepository users) {
        this.history = history;
        this.users = users;
    }

    /**
     * Ghi bước INITIAL cho một tài khoản vừa tạo, mang trình độ khởi đầu và lấy giờ tạo tài khoản làm mốc. Gọi ĐƯỢC LẶP LẠI: xóa các dòng cũ của người này
     * trước rồi ghi lại một dòng duy nhất. Cần vậy vì đăng ký lại bằng email của tài khoản CHƯA xác nhận thì ghi đè tài khoản đó
     * (có thể chọn trình độ khác), và dữ liệu cũ không được còn sót.
     */
    @Transactional
    public void recordInitial(User user) {
        history.deleteAllOf(user.getId());
        history.save(new LevelHistory(user.getId(), null, user.getLevel(), LevelHistory.INITIAL, user.getCreatedAt()));
    }

    /**
     * Hành trình của một người, cũ nhất trước. Người dùng không có dòng nào (tài khoản tạo ngoài luồng đăng ký, ví dụ dữ liệu dựng bằng SQL) thì
     * trả một bước INITIAL tạm theo trình độ hiện tại và ngày tạo tài khoản, để app luôn có ít nhất một phần tử.
     */
    @Transactional(readOnly = true)
    public LevelHistoryResponse of(Long userId) {
        User user = users.findById(userId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Tài khoản không tồn tại"));
        List<LevelHistoryEntryResponse> entries = history.findByUserIdOrderByIdAsc(userId).stream()
                .map(h -> new LevelHistoryEntryResponse(h.getFromLevel(), h.getToLevel(), h.getReason(), h.getCreatedAt()))
                .toList();
        if (entries.isEmpty()) {
            entries = List.of(new LevelHistoryEntryResponse(null, user.getLevel(), LevelHistory.INITIAL, user.getCreatedAt()));
        }
        return new LevelHistoryResponse(user.getLevel(), user.getLevelChangedAt(), entries);
    }
}
