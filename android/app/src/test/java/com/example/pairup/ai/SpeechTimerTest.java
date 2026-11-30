package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SpeechTimerTest {

    private static final double EPS = 0.001;

    @Test
    public void countsFromFirstToLastChangeOfText() {
        SpeechTimer timer = new SpeechTimer();
        timer.onPartial("i", 10_000);
        timer.onPartial("i like", 12_000);
        timer.onPartial("i like coffee", 16_000);
        timer.onPartial("i like coffee", 17_500);   // chữ không đổi: đang im lặng
        // máy chốt câu muộn hơn: không được tính khoảng chờ
        assertEquals(6.0, timer.seconds(19_000), EPS);
    }

    @Test
    public void onePartialRunsUntilResult() {
        SpeechTimer timer = new SpeechTimer();
        timer.onPartial("hello there", 10_000);
        assertEquals(3.0, timer.seconds(13_000), EPS);
    }

    @Test
    public void noPartialAndVeryShortSpeech() {
        SpeechTimer timer = new SpeechTimer();
        assertEquals(2.0, timer.seconds(50_000), EPS);
        timer.onPartial("yes", 1_000);
        timer.onPartial("yes.", 1_200);
        assertEquals(1.0, timer.seconds(3_000), EPS);
    }

    @Test
    public void resetStartsANewSentence() {
        SpeechTimer timer = new SpeechTimer();
        timer.onPartial("first", 1_000);
        timer.onPartial("first sentence", 9_000);
        timer.reset();
        timer.onPartial("second", 20_000);
        timer.onPartial("second one", 22_000);
        assertEquals(2.0, timer.seconds(25_000), EPS);
    }
}
