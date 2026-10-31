package com.example.pairup.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Phần tính toán kích thước khi chuẩn bị ảnh đại diện (phần giải mã/nén cần Android nên thử trên máy ảo). */
public class ImageCompressorTest {

    @Test
    public void smallImageIsNotDownsampled() {
        assertEquals(1, ImageCompressor.sampleSizeFor(800, 600, 1600));
        assertEquals(1, ImageCompressor.sampleSizeFor(1600, 1200, 1600));
        assertEquals(1, ImageCompressor.sampleSizeFor(3199, 2000, 1600));
    }

    @Test
    public void bigImageIsDownsampledByPowersOfTwoButNeverBelowTarget() {
        assertEquals(2, ImageCompressor.sampleSizeFor(4000, 3000, 1600));     // 2000x1500, còn >= 1600
        assertEquals(2, ImageCompressor.sampleSizeFor(3264, 2448, 1600));
        assertEquals(4, ImageCompressor.sampleSizeFor(8000, 6000, 1600));
        assertEquals(8, ImageCompressor.sampleSizeFor(12800, 9600, 1600));
    }

    @Test
    public void sampleSizeUsesLongestSideForPortraitToo() {
        assertEquals(2, ImageCompressor.sampleSizeFor(3000, 4000, 1600));
    }

    @Test
    public void fitWithinKeepsRatio() {
        assertArrayEquals(new int[]{1600, 1200}, ImageCompressor.fitWithin(4000, 3000, 1600));
        assertArrayEquals(new int[]{1200, 1600}, ImageCompressor.fitWithin(3000, 4000, 1600));
        assertArrayEquals(new int[]{1600, 900}, ImageCompressor.fitWithin(1920, 1080, 1600));
    }

    @Test
    public void fitWithinNeverUpscales() {
        assertArrayEquals(new int[]{800, 600}, ImageCompressor.fitWithin(800, 600, 1600));
        assertArrayEquals(new int[]{1600, 1600}, ImageCompressor.fitWithin(1600, 1600, 1600));
    }

    @Test
    public void fitWithinNeverReturnsZero() {
        int[] size = ImageCompressor.fitWithin(10000, 1, 640);
        assertEquals(640, size[0]);
        assertEquals(1, size[1]);
    }
}
