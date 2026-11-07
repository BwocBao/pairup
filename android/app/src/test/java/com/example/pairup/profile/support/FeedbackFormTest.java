package com.example.pairup.profile.support;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.example.pairup.network.ApiModels.FeedbackRequest;
import java.util.Arrays;
import org.junit.Test;

/** Dựng yêu cầu gửi góp ý từ biểu mẫu: mỗi tab chỉ gửi trường của mình, nội dung được cắt gọn, nội dung rỗng bị từ chối. */
public class FeedbackFormTest {

    private static final boolean[] NONE = new boolean[5];

    @Test
    public void suggestionCarriesRatingButNoAreas() {
        FeedbackRequest r = FeedbackForm.toRequest(false, "  Rất tiện  ", 4, new boolean[] {true, true, true, true, true});

        assertEquals("SUGGESTION", r.type);
        assertEquals("Rất tiện", r.content);
        assertEquals(Integer.valueOf(4), r.rating);
        assertNull("góp ý không gửi khu vực dù chip đang bật", r.areas);
    }

    @Test
    public void bugCarriesSelectedAreasInServerCodesButNoRating() {
        // Chip theo thứ tự: Đăng nhập, Ghép cặp, Âm thanh/Cuộc gọi, Gia sư AI, Thông báo
        FeedbackRequest r = FeedbackForm.toRequest(true, "Cuộc gọi mất tiếng", 5, new boolean[] {false, false, true, false, true});

        assertEquals("BUG", r.type);
        assertEquals(Arrays.asList("CALL", "NOTIFICATION"), r.areas);
        assertNull("báo lỗi không gửi số sao", r.rating);
    }

    @Test
    public void bugWithoutAnyChipSendsNoAreasField() {
        FeedbackRequest r = FeedbackForm.toRequest(true, "Lỗi lạ", 5, NONE);

        assertNull(r.areas);
    }

    @Test
    public void areaCodesMatchTheServerWhitelistAndAreDistinct() {
        // Server chỉ nhận đúng năm mã này; sai một mã là cả yêu cầu bị 400
        assertArrayEquals(new String[] {"LOGIN", "MATCHING", "CALL", "AI_TUTOR", "NOTIFICATION"}, FeedbackForm.AREA_CODES);
        assertEquals(5, Arrays.stream(FeedbackForm.AREA_CODES).distinct().count());
    }

    @Test
    public void blankContentIsRejected() {
        assertNull(FeedbackForm.toRequest(false, "", 5, NONE));
        assertNull(FeedbackForm.toRequest(true, "   \n\t ", 5, NONE));
    }

    @Test
    public void ratingIsClampedToOneThroughFive() {
        assertEquals(Integer.valueOf(1), FeedbackForm.toRequest(false, "x", 0, NONE).rating);
        assertEquals(Integer.valueOf(1), FeedbackForm.toRequest(false, "x", -3, NONE).rating);
        assertEquals(Integer.valueOf(5), FeedbackForm.toRequest(false, "x", 9, NONE).rating);
    }

    @Test
    public void overlongContentIsCutToServerLimit() {
        String longText = "a".repeat(FeedbackForm.MAX_CONTENT + 50);

        FeedbackRequest r = FeedbackForm.toRequest(false, longText, 5, NONE);

        assertEquals(FeedbackForm.MAX_CONTENT, r.content.length());
    }

    @Test
    public void shortMaskIsToleratedWithoutCrashing() {
        FeedbackRequest r = FeedbackForm.toRequest(true, "x", 5, new boolean[] {true});

        assertEquals(Arrays.asList("LOGIN"), r.areas);
    }
}
