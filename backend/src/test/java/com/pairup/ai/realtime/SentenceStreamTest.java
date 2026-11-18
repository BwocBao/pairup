package com.pairup.ai.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.realtime.SentenceStream.StreamAbortedException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cắt lời đáp đang về từng đoạn thành câu (truyền luồng): luôn cho ra ĐÚNG các câu như khi chờ trọn lời đáp rồi tách, dù đoạn chữ cắt ở đâu, và phát câu sớm
 * (không chờ hết lời đáp).
 */
class SentenceStreamTest {

    private static final List<String> TEXTS = List.of(
            "Nice to meet you. Where are you from? I live in Hanoi!",
            "Sure.   No problem... What would you like to drink?",
            "The price is 3.5 dollars. Is that okay?",
            "Hello there",
            "One sentence only.",
            "Wait! Really? Yes. Okay.");

    private final List<String> sent = new ArrayList<>();
    private final List<Integer> indexes = new ArrayList<>();

    private SentenceStream stream(AtomicBoolean wanted) {
        return new SentenceStream((i, s) -> {
            indexes.add(i);
            sent.add(s);
        }, wanted::get);
    }

    @Test
    @DisplayName("Chữ cắt ở MỌI vị trí có thể (hai đoạn): các câu y hệt SentenceSplitter, đúng thứ tự và chỉ số")
    void anySplitPointGivesTheSameSentences() {
        for (String text : TEXTS) {
            for (int cut = 0; cut <= text.length(); cut++) {
                sent.clear();
                indexes.clear();
                SentenceStream s = stream(new AtomicBoolean(true));
                s.accept(text.substring(0, cut));
                s.accept(text.substring(cut));
                s.finish(text.strip());
                assertThat(sent).as("%s | cắt tại %d", text, cut).containsExactlyElementsOf(SentenceSplitter.split(text));
                assertThat(indexes).containsExactlyElementsOf(java.util.stream.IntStream.range(0, sent.size()).boxed().toList());
                assertThat(s.sentCount()).isEqualTo(sent.size());
            }
        }
    }

    @Test
    void characterByCharacterGivesTheSameSentences() {
        for (String text : TEXTS) {
            sent.clear();
            SentenceStream s = stream(new AtomicBoolean(true));
            for (char c : text.toCharArray()) {
                s.accept(String.valueOf(c));
            }
            s.finish(text.strip());
            assertThat(sent).as(text).containsExactlyElementsOf(SentenceSplitter.split(text));
        }
    }

    @Test
    @DisplayName("Câu phát SỚM: câu đầu ra ngay khi chữ của câu sau bắt đầu về, câu cuối chỉ ra khi hết luồng")
    void aSentenceIsEmittedAsSoonAsTheNextOneStarts() {
        SentenceStream s = stream(new AtomicBoolean(true));

        s.accept("Nice to meet you.");
        assertThat(sent).as("dấu chấm cuối đoạn có thể là dở dang").isEmpty();
        s.accept(" Where");
        assertThat(sent).containsExactly("Nice to meet you.");
        s.accept(" are you from?");
        assertThat(sent).as("câu cuối chờ hết luồng").hasSize(1);
        s.finish("Nice to meet you. Where are you from?");

        assertThat(sent).containsExactly("Nice to meet you.", "Where are you from?");
    }

    @Test
    void noPunctuationMeansOneSentenceAtTheEnd() {
        SentenceStream s = stream(new AtomicBoolean(true));
        s.accept("Hello ");
        s.accept("there my friend");
        assertThat(sent).isEmpty();

        s.finish("Hello there my friend");

        assertThat(sent).containsExactly("Hello there my friend");
    }

    @Test
    @DisplayName("Không còn cần lời đáp (đã ngắt): ném StreamAbortedException TRƯỚC khi phát câu, các câu sau không bao giờ phát")
    void anAbortStopsBeforeTheNextSentence() {
        AtomicBoolean wanted = new AtomicBoolean(true);
        SentenceStream s = stream(wanted);
        s.accept("First one. Second");
        assertThat(sent).containsExactly("First one.");

        wanted.set(false);

        assertThatThrownBy(() -> s.accept(" one. Third")).isInstanceOf(StreamAbortedException.class);
        assertThat(sent).containsExactly("First one.");
        assertThat(s.sentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("finish() chốt lời đáp rồi nên không hỏi lại stillWanted")
    void finishDoesNotAskAgain() {
        AtomicBoolean wanted = new AtomicBoolean(true);
        SentenceStream s = stream(wanted);
        s.accept("Only one sentence.");
        wanted.set(false);

        s.finish("Only one sentence.");

        assertThat(sent).containsExactly("Only one sentence.");
    }

    @Test
    void sentTextJoinsWhatWasSentAndEmptyChunksAreIgnored() {
        SentenceStream s = stream(new AtomicBoolean(true));
        s.accept(null);
        s.accept("");
        s.accept("A one. B two. C");

        assertThat(s.sentText()).isEqualTo("A one. B two.");
        assertThat(s.sentCount()).isEqualTo(2);
    }
}
