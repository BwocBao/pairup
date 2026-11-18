package com.pairup.ai.realtime;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Cắt lời đáp đang VỀ TỪNG ĐOẠN (streaming) thành câu và phát từng câu ngay khi câu đó chắc chắn đã xong, thay vì chờ cả lời đáp. Dùng cùng quy tắc tách câu với
 * {@link SentenceSplitter}, nên các câu phát đi y hệt như khi chờ trọn lời đáp rồi mới tách (kể cả khi đoạn chữ cắt giữa câu hay giữa dấu câu).
 *
 * Một câu chỉ được coi là xong khi đã có chữ của câu SAU nó (vì dấu chấm cuối đoạn có thể là dở dang), nên câu cuối chỉ phát ở {@link #finish}.
 * Trước mỗi câu phát đi có hỏi {@code stillWanted}: false (người học đã bấm Ngắt, buổi bị xóa...) thì ném {@link StreamAbortedException} để người gọi dừng việc đọc luồng.
 */
public final class SentenceStream {

    /** Nơi nhận từng câu: {@code index} từ 0. */
    public interface Sink {
        void sentence(int index, String text);
    }

    /** Không còn cần lời đáp này nữa (đã ngắt hoặc hủy): dừng đọc luồng, bỏ phần còn lại. */
    public static class StreamAbortedException extends RuntimeException {
        public StreamAbortedException() {
            super("Lời đáp không còn cần nữa, dừng phát");
        }
    }

    private final Sink sink;
    private final BooleanSupplier stillWanted;
    private final StringBuilder buffer = new StringBuilder();
    private final List<String> sent = new ArrayList<>();

    public SentenceStream(Sink sink, BooleanSupplier stillWanted) {
        this.sink = sink;
        this.stillWanted = stillWanted;
    }

    /** Nhận thêm một đoạn chữ; phát các câu đã chắc chắn xong. */
    public void accept(String chunk) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        buffer.append(chunk);
        List<String> parts = SentenceSplitter.split(buffer.toString());
        for (int i = sent.size(); i < parts.size() - 1; i++) {
            emit(parts.get(i), true);
        }
    }

    /** Hết luồng: phát nốt các câu còn lại của lời đáp trọn vẹn {@code fullText} (không hỏi {@code stillWanted}: lời đáp đã được chốt). */
    public void finish(String fullText) {
        List<String> all = SentenceSplitter.split(fullText);
        for (int i = sent.size(); i < all.size(); i++) {
            emit(all.get(i), false);
        }
    }

    private void emit(String sentence, boolean check) {
        if (check && !stillWanted.getAsBoolean()) {
            throw new StreamAbortedException();
        }
        sink.sentence(sent.size(), sentence);
        sent.add(sentence);
    }

    /** Số câu đã phát. */
    public int sentCount() {
        return sent.size();
    }

    /** Các câu đã phát nối lại (cách nhau một dấu cách): lời đáp dở dang khi luồng đứt giữa chừng. */
    public String sentText() {
        return String.join(" ", sent);
    }
}
