package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gia sư AI giả lập, chạy hoàn toàn offline.
 *
 * <p>Chấm lỗi bằng một bộ quy tắc ngữ pháp thường gặp và chọn câu hỏi tiếp theo trong kịch bản
 * soạn sẵn của chủ đề. Đây là bản thay thế tạm cho LLM thật; giữ nguyên chữ ký
 * {@link TutorEngine#reply} để sau này chỉ cần đổi implementation.</p>
 */
public final class FakeTutorEngine implements TutorEngine {

    private static final String[] PRAISE = {"Great!", "Nice!", "Wonderful!", "Good job!"};

    private static final List<Rule> RULES = new ArrayList<>();

    static {
        RULES.add(new Rule("\\bhave reservation\\b", "have a reservation",
                "Thiếu mạo từ \"a\" trước reservation"));
        RULES.add(new Rule("\\bI want\\b", "I would like",
                "Dùng \"I would like\" để nói lịch sự hơn"));
        RULES.add(new Rule("\\bgo to museum\\b", "go to the museum",
                "Thiếu mạo từ \"the\" trước museum"));
        RULES.add(new Rule("\\bI am agree\\b", "I agree",
                "Không dùng \"am\" trước \"agree\""));
        RULES.add(new Rule("\\bmore better\\b", "better",
                "Không dùng \"more\" với \"better\""));
        RULES.add(new Rule("\\bI have (\\d+) years old\\b", "I am $1 years old",
                "Tiếng Anh dùng \"I am ... years old\""));
        RULES.add(new Rule("\\bpeople is\\b", "people are",
                "\"People\" là số nhiều nên dùng \"are\""));
        RULES.add(new Rule("\\bdidn't went\\b", "didn't go",
                "Sau \"didn't\" dùng động từ nguyên mẫu"));
        RULES.add(new Rule("\\bdiscuss about\\b", "discuss",
                "\"Discuss\" không đi với \"about\""));
        RULES.add(new Rule("\\binformations\\b", "information",
                "\"Information\" là danh từ không đếm được"));
        RULES.add(new Rule("\\badvices\\b", "advice",
                "\"Advice\" là danh từ không đếm được"));
        RULES.add(new Rule("\\benvironment problem\\b", "environmental problem",
                "Dùng tính từ \"environmental\" trước danh từ"));
        RULES.add(new Rule("\\bI very like\\b", "I really like",
                "Dùng \"really\" thay cho \"very\" trước động từ"));
        RULES.add(new Rule("\\bgo to home\\b", "go home",
                "Không dùng \"to\" trước \"home\""));
        RULES.add(new Rule("\\bexplain me\\b", "explain to me",
                "\"Explain\" cần giới từ \"to\" trước người nghe"));
    }

    @NonNull
    @Override
    public TutorReply reply(@NonNull PracticeTopic topic,
                            @NonNull List<TutorTurn> history,
                            @NonNull String transcript) {
        String said = transcript.trim();
        TutorCorrection correction = correct(said);

        int userTurns = 0;
        for (TutorTurn turn : history) {
            if (turn.isUser()) {
                userTurns++;
            }
        }
        String praise = PRAISE[Math.min(userTurns, PRAISE.length - 1)];
        String reply = praise + " " + topic.questionAt(userTurns);
        return new TutorReply(correction, reply);
    }

    @Nullable
    private TutorCorrection correct(@NonNull String said) {
        if (said.isEmpty()) {
            return null;
        }
        String corrected = said;
        List<String> explanations = new ArrayList<>();
        for (Rule rule : RULES) {
            Matcher matcher = rule.pattern.matcher(corrected);
            if (!matcher.find()) {
                continue;
            }
            corrected = matcher.replaceAll(rule.replacement);
            if (!explanations.contains(rule.explanation)) {
                explanations.add(rule.explanation);
            }
        }
        if (explanations.isEmpty() || corrected.equals(said)) {
            return null;
        }
        return new TutorCorrection(said, corrected, join(explanations));
    }

    @NonNull
    private static String join(@NonNull List<String> parts) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                builder.append("; ");
            }
            builder.append(parts.get(i));
        }
        return builder.toString();
    }

    private static final class Rule {
        private final Pattern pattern;
        private final String replacement;
        private final String explanation;

        private Rule(@NonNull String regex, @NonNull String replacement, @NonNull String explanation) {
            this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
            this.replacement = replacement;
            this.explanation = explanation;
        }
    }
}
