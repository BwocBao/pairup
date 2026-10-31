package com.example.pairup.core.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

/** Chữ cái và màu của ảnh đại diện mặc định. */
public class LetterAvatarDrawableTest {

    @Test
    public void initialIsFirstLetterUppercase() {
        assertEquals("A", LetterAvatarDrawable.initialOf("an"));
        assertEquals("N", LetterAvatarDrawable.initialOf("  Nguyễn An "));
        assertEquals("Đ", LetterAvatarDrawable.initialOf("đức"));
    }

    @Test
    public void emptyNameGivesQuestionMark() {
        assertEquals("?", LetterAvatarDrawable.initialOf(null));
        assertEquals("?", LetterAvatarDrawable.initialOf(""));
        assertEquals("?", LetterAvatarDrawable.initialOf("   "));
    }

    @Test
    public void colorIsStablePerName() {
        assertEquals(LetterAvatarDrawable.colorFor("Linh"), LetterAvatarDrawable.colorFor("Linh"));
        assertEquals(LetterAvatarDrawable.colorFor("Linh"), LetterAvatarDrawable.colorFor("  linh "));
    }

    @Test
    public void differentNamesCanHaveDifferentColors() {
        boolean differs = false;
        String[] names = {"An", "Binh", "Chi", "Dung", "Em", "Phuc", "Giang", "Hoa"};
        for (String n : names) {
            if (LetterAvatarDrawable.colorFor(n) != LetterAvatarDrawable.colorFor(names[0])) {
                differs = true;
            }
        }
        assertEquals(true, differs);
        assertNotEquals(0, LetterAvatarDrawable.colorFor(null));
    }
}
