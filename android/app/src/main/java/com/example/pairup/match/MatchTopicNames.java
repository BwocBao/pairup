package com.example.pairup.match;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.MatchTopic;
import java.util.List;

/**
 * Tên hiển thị của chủ đề ghép cặp theo MÃ. Danh sách chủ đề do admin quản lý trên server nên app KHÔNG giữ danh sách cứng: màn Luyện với người tải
 * {@code GET /api/topics} và ghi tên vào bộ nhớ máy bằng {@link #remember}; các màn khác (phòng, kết thúc buổi: {@code session.topic} chỉ là mã) tra tên ở đây.
 *
 * <p>Thứ tự tra: (1) tên server trả lần gần nhất (admin đổi tên thì lần mở màn Luyện với người kế tiếp cập nhật); (2) tên có sẵn trong {@code strings.xml}
 * ({@code match_topic_<MÃ>}) cho 10 chủ đề ban đầu, dùng khi máy chưa từng tải được danh sách (ví dụ mất mạng); (3) không biết thì null: màn không hiện tên chủ đề
 * (cũng là trường hợp chủ đề đã bị admin ẩn).</p>
 */
final class MatchTopicNames {

    private static final String PREFS = "match_topic_names";

    private MatchTopicNames() {
    }

    /** Ghi tên các chủ đề server vừa trả (thay hẳn lần trước: chủ đề đã ẩn không còn trong bộ nhớ). */
    static void remember(@NonNull Context context, @NonNull List<MatchTopic> topics) {
        SharedPreferences.Editor editor = prefs(context).edit().clear();
        for (MatchTopic topic : topics) {
            if (topic.code != null && topic.name != null) {
                editor.putString(topic.code, topic.name);
            }
        }
        editor.apply();
    }

    /** Tên hiển thị của chủ đề {@code code}; null nếu {@code code} là null, rỗng hoặc không biết. */
    @Nullable
    static String nameOf(@NonNull Context context, @Nullable String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        String remembered = prefs(context).getString(code, null);
        if (remembered != null) {
            return remembered;
        }
        int id = context.getResources().getIdentifier("match_topic_" + code, "string", context.getPackageName());
        return id == 0 ? null : context.getString(id);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
