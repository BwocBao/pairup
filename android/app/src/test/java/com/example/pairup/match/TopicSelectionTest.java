package com.example.pairup.match;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** Quy tắc chọn chủ đề ở màn Luyện với người: tối đa 5, chỉ chọn trong danh sách server đang hiện, giữ thứ tự hiển thị. */
public class TopicSelectionTest {

    private static final List<String> ALL = Arrays.asList("TECH", "WORK", "TRAVEL", "MUSIC", "MOVIES", "FOOD", "SPORTS");

    @Test
    public void toggleAddsThenRemoves() {
        TopicSelection s = new TopicSelection();
        assertEquals(TopicSelection.Toggle.ADDED, s.toggle("TECH"));
        assertTrue(s.isSelected("TECH"));
        assertEquals(TopicSelection.Toggle.REMOVED, s.toggle("TECH"));
        assertFalse(s.isSelected("TECH"));
        assertEquals(0, s.size());
    }

    @Test
    public void sixthTopicIsRefusedButRemovingAlwaysWorks() {
        TopicSelection s = new TopicSelection();
        for (String code : ALL.subList(0, 5)) {
            assertEquals(TopicSelection.Toggle.ADDED, s.toggle(code));
        }
        assertEquals(TopicSelection.Toggle.LIMIT_REACHED, s.toggle("FOOD"));
        assertFalse(s.isSelected("FOOD"));
        assertEquals(5, s.size());
        assertEquals(TopicSelection.Toggle.REMOVED, s.toggle("TECH"));                // đủ 5 vẫn bỏ chọn được, rồi thêm lại được
        assertEquals(TopicSelection.Toggle.ADDED, s.toggle("FOOD"));
    }

    @Test
    public void restoreKeepsOnlyAvailableTopicsWithoutDuplicates() {
        TopicSelection s = new TopicSelection();
        s.restore(Arrays.asList("TRAVEL", "HIDDEN", "TRAVEL", "FOOD"), ALL);          // HIDDEN: admin đã ẩn, trùng TRAVEL bỏ
        assertEquals(Arrays.asList("TRAVEL", "FOOD"), s.inOrder(ALL));
    }

    @Test
    public void restoreStopsAtTheLimitAndReplacesThePreviousSelection() {
        TopicSelection s = new TopicSelection();
        s.toggle("SPORTS");
        s.restore(ALL, ALL);                                                         // server lưu 7 (dữ liệu lạ): chỉ lấy 5 đầu
        assertEquals(5, s.size());
        assertFalse("lựa chọn cũ bị thay hẳn", s.isSelected("SPORTS"));
    }

    @Test
    public void restoreFromNullGivesEmpty() {
        TopicSelection s = new TopicSelection();
        s.toggle("TECH");
        s.restore(null, ALL);
        assertEquals(0, s.size());
        s.restore(Collections.emptyList(), ALL);
        assertEquals(0, s.size());
    }

    @Test
    public void retainOnlyDropsTopicsThatDisappeared() {
        TopicSelection s = new TopicSelection();
        s.toggle("TECH");
        s.toggle("FOOD");
        s.retainOnly(Arrays.asList("TECH", "WORK"));
        assertEquals(Collections.singletonList("TECH"), s.inOrder(ALL));
    }

    @Test
    public void inOrderFollowsTheDisplayOrderNotTheOrderOfClicking() {
        TopicSelection s = new TopicSelection();
        s.toggle("FOOD");
        s.toggle("TECH");
        s.toggle("MUSIC");
        assertEquals(Arrays.asList("TECH", "MUSIC", "FOOD"), s.inOrder(ALL));
        assertEquals(Collections.singletonList("FOOD"), s.inOrder(Arrays.asList("FOOD", "X")));
    }
}
