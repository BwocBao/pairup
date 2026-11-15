package com.pairup.match.service;

import com.pairup.common.error.ApiException;
import com.pairup.match.dto.MatchPreferencesRequest;
import com.pairup.match.dto.MatchPreferencesResponse;
import com.pairup.user.entity.UserPreference;
import com.pairup.user.service.SettingsService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Đọc và sửa bộ lọc ghép cặp (trình độ, chủ đề) của người dùng. Lưu trong user_preference; lượt tìm kế tiếp mới dùng giá trị mới. */
@Service
public class MatchPreferenceService {

    private final SettingsService settings;
    private final MatchTopicService topicService;

    public MatchPreferenceService(SettingsService settings, MatchTopicService topicService) {
        this.settings = settings;
        this.topicService = topicService;
    }

    @Transactional
    public MatchPreferencesResponse get(Long me) {
        return toResponse(settings.get(me));
    }

    /**
     * Sửa từng phần. Sau khi sửa: ít nhất một cờ trình độ phải bật (không thì không ai hợp), chủ đề phải đang hiện trong danh sách (đã ẩn thì không chọn thêm được), không trùng, tối đa
     * {@link MatchTopics#MAX_PER_USER}. Sai thì 400 VALIDATION_ERROR và KHÔNG đổi gì.
     */
    @Transactional
    public MatchPreferencesResponse update(Long me, MatchPreferencesRequest req) {
        UserPreference p = settings.get(me);
        boolean same = req.matchSame() != null ? req.matchSame() : p.isMatchSame();
        boolean lower = req.matchLower() != null ? req.matchLower() : p.isMatchLower();
        boolean higher = req.matchHigher() != null ? req.matchHigher() : p.isMatchHigher();
        if (!same && !lower && !higher) {
            throw invalid("Phải chấp nhận ít nhất một nhóm trình độ (cùng bậc, thấp hơn hoặc cao hơn)");
        }
        List<String> topics = p.getTopics();
        if (req.topics() != null) {
            LinkedHashSet<String> unique = new LinkedHashSet<>();
            for (String t : req.topics()) {
                if (!topicService.isActive(t)) {
                    throw invalid("Chủ đề không hợp lệ: " + t);
                }
                unique.add(t);
            }
            if (unique.size() > MatchTopics.MAX_PER_USER) {
                throw invalid("Chỉ chọn tối đa " + MatchTopics.MAX_PER_USER + " chủ đề");
            }
            topics = new ArrayList<>(unique);
        }
        p.setMatchSame(same);
        p.setMatchLower(lower);
        p.setMatchHigher(higher);
        p.setTopics(topics);
        return toResponse(p);
    }

    private static MatchPreferencesResponse toResponse(UserPreference p) {
        return new MatchPreferencesResponse(p.isMatchSame(), p.isMatchLower(), p.isMatchHigher(), List.copyOf(p.getTopics()));
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
