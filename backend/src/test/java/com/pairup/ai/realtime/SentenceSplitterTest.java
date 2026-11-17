package com.pairup.ai.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Tách lời đáp của gia sư thành từng câu cho sự kiện REPLY_SENTENCE. */
class SentenceSplitterTest {

    @Test
    void splitsOnSentenceEndsAndKeepsThePunctuation() {
        assertThat(SentenceSplitter.split("Nice to meet you. Where are you from? I live in Hanoi!"))
                .containsExactly("Nice to meet you.", "Where are you from?", "I live in Hanoi!");
    }

    @Test
    void aReplyWithoutPunctuationIsOneSentence() {
        assertThat(SentenceSplitter.split("Tell me more about your trip")).containsExactly("Tell me more about your trip");
    }

    @Test
    void decimalNumbersAndAbbreviationsWithoutASpaceAreNotSplit() {
        assertThat(SentenceSplitter.split("It costs 3.5 dollars. Is that okay?")).containsExactly("It costs 3.5 dollars.", "Is that okay?");
        assertThat(SentenceSplitter.split("Visit example.com today.")).containsExactly("Visit example.com today.");
    }

    @Test
    void extraWhitespaceAndNewlinesAreNormalised() {
        assertThat(SentenceSplitter.split("  First one.\n\nSecond one!   Third?  ")).containsExactly("First one.", "Second one!", "Third?");
    }

    @Test
    void repeatedPunctuationStaysWithItsSentence() {
        assertThat(SentenceSplitter.split("Really?! Yes... I think so.")).containsExactly("Really?!", "Yes...", "I think so.");
    }

    @Test
    void emptyAndNullGiveNoSentences() {
        assertThat(SentenceSplitter.split("")).isEmpty();
        assertThat(SentenceSplitter.split("   \n ")).isEmpty();
        assertThat(SentenceSplitter.split(null)).isEmpty();
    }

    @Test
    void joiningTheSentencesGivesTheNormalisedReplyBack() {
        String reply = "Good morning. How was your weekend? Mine was great!";
        assertThat(String.join(" ", SentenceSplitter.split(reply))).isEqualTo(reply);
        assertThat(SentenceSplitter.split("Vietnamese works too. Xin chào! Bạn khỏe không?")).isEqualTo(List.of("Vietnamese works too.", "Xin chào!", "Bạn khỏe không?"));
    }
}
