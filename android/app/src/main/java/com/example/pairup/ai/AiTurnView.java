package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiTurn;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Một lượt hội thoại để vẽ ở màn xem lại buổi (hàm thuần, có test {@code AiTurnViewTest}). Thẻ sửa lỗi của server là JSON
 * {@code {has_error, corrected, explanation_vi, ...}}: chỉ có thẻ khi {@code has_error = true} và có câu đã sửa. Chữ null (nội dung đã bị xóa) thành rỗng.
 */
public final class AiTurnView {

    public final String learnerText;
    public final String aiReply;
    @Nullable
    public final TutorCorrection correction;

    private AiTurnView(String learnerText, String aiReply, @Nullable TutorCorrection correction) {
        this.learnerText = learnerText;
        this.aiReply = aiReply;
        this.correction = correction;
    }

    @NonNull
    public static AiTurnView from(@NonNull AiTurn turn) {
        return new AiTurnView(turn.learnerText == null ? "" : turn.learnerText.trim(), turn.aiReply == null ? "" : turn.aiReply.trim(),
                correctionOf(turn.correction));
    }

    /** Lượt không còn nội dung nào để hiện (đã bị xóa). */
    public boolean isEmpty() {
        return learnerText.isEmpty() && aiReply.isEmpty();
    }

    @Nullable
    static TutorCorrection correctionOf(@Nullable JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }
        JsonObject json = element.getAsJsonObject();
        if (!boolOf(json.get("has_error"))) {
            return null;
        }
        String corrected = stringOf(json.get("corrected"));
        if (corrected.isEmpty()) {
            return null;
        }
        return new TutorCorrection("", corrected, stringOf(json.get("explanation_vi")));
    }

    private static boolean boolOf(@Nullable JsonElement e) {
        try {
            return e != null && !e.isJsonNull() && e.getAsBoolean();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static String stringOf(@Nullable JsonElement e) {
        try {
            return e == null || e.isJsonNull() ? "" : e.getAsString().trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }
}
