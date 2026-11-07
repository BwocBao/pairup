package com.example.pairup.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.history.HistoryRows.Row;
import com.example.pairup.history.HistoryRows.Section;
import com.example.pairup.history.HistoryRows.Stats;
import com.example.pairup.network.ApiModels.MatchHistoryItem;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Dựng danh sách Lịch sử luyện tập: tiêu đề theo ngày (theo GIỜ MÁY chứ không theo UTC) và ba ô thống kê. */
public class HistoryRowsTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 7);

    private static MatchHistoryItem item(String startedAt, Integer seconds, String friendStatus) {
        MatchHistoryItem i = new MatchHistoryItem();
        i.startedAt = startedAt;
        i.durationSeconds = seconds;
        i.friendStatus = friendStatus;
        return i;
    }

    @Test
    public void headersAppearWhenTheDayChanges() {
        List<MatchHistoryItem> items = new ArrayList<>();
        items.add(item("2026-11-07T05:00:00Z", 720, "NONE"));    // 12:00 ngày 07/11 giờ Việt Nam
        items.add(item("2026-11-07T01:00:00Z", 300, "NONE"));    // cùng ngày
        items.add(item("2026-11-06T10:00:00Z", 480, "FRIENDS"));
        items.add(item("2026-10-05T10:00:00Z", 60, "NONE"));

        List<Row> rows = HistoryRows.build(items, VN, TODAY);

        assertEquals(7, rows.size());                           // 3 tiêu đề + 4 buổi
        assertTrue(rows.get(0).header);
        assertEquals(Section.TODAY, rows.get(0).section);
        assertFalse(rows.get(1).header);
        assertFalse(rows.get(2).header);
        assertTrue(rows.get(3).header);
        assertEquals(Section.YESTERDAY, rows.get(3).section);
        assertTrue(rows.get(5).header);
        assertEquals(Section.OLDER, rows.get(5).section);
        assertEquals(LocalDate.of(2026, 10, 5), rows.get(5).date);
        assertNull(rows.get(0).item);
    }

    @Test
    public void dayBoundaryFollowsTheDeviceZoneNotUtc() {
        // 18:00 UTC ngày 06/11 là 01:00 ngày 07/11 ở Việt Nam: phải nằm ở HÔM NAY, không phải HÔM QUA
        List<MatchHistoryItem> items = new ArrayList<>();
        items.add(item("2026-11-06T18:00:00Z", 60, "NONE"));

        List<Row> rows = HistoryRows.build(items, VN, TODAY);

        assertEquals(Section.TODAY, rows.get(0).section);
        assertEquals(LocalDate.of(2026, 11, 7), rows.get(0).date);
        List<Row> inUtc = HistoryRows.build(items, ZoneId.of("UTC"), TODAY);
        assertEquals("cùng buổi, ở múi giờ UTC thì là hôm qua", Section.YESTERDAY, inUtc.get(0).section);
    }

    @Test
    public void itemsWithBrokenTimeAreSkipped() {
        List<MatchHistoryItem> items = new ArrayList<>();
        items.add(item(null, 60, "NONE"));
        items.add(item("không phải ngày", 60, "NONE"));
        items.add(item("2026-11-07T05:00:00Z", 60, "NONE"));

        List<Row> rows = HistoryRows.build(items, VN, TODAY);

        assertEquals(2, rows.size());
    }

    @Test
    public void emptyListGivesNoRows() {
        assertTrue(HistoryRows.build(new ArrayList<>(), VN, TODAY).isEmpty());
    }

    @Test
    public void statsSumMinutesAndCountFriends() {
        List<MatchHistoryItem> items = new ArrayList<>();
        items.add(item("2026-11-07T05:00:00Z", 720, "FRIENDS"));
        items.add(item("2026-11-07T04:00:00Z", 480, "NONE"));
        items.add(item("2026-11-06T04:00:00Z", 300, "REQUEST_SENT"));
        items.add(item("2026-11-05T04:00:00Z", null, "FRIENDS"));        // chưa vào phòng gọi: vẫn là một buổi, 0 phút

        Stats stats = HistoryRows.stats(items);

        assertEquals(4, stats.sessions);
        assertEquals("1500 giây = 25 phút", 25, stats.minutes);
        assertEquals(2, stats.friends);
    }

    @Test
    public void statsOfNothingAreZero() {
        Stats stats = HistoryRows.stats(new ArrayList<>());

        assertEquals(0, stats.sessions);
        assertEquals(0, stats.minutes);
        assertEquals(0, stats.friends);
    }

    @Test
    public void sectionsAndTitles() {
        assertEquals(Section.TODAY, HistoryRows.sectionOf(TODAY, TODAY));
        assertEquals(Section.YESTERDAY, HistoryRows.sectionOf(TODAY.minusDays(1), TODAY));
        assertEquals(Section.OLDER, HistoryRows.sectionOf(TODAY.minusDays(2), TODAY));
        assertEquals(Section.OLDER, HistoryRows.sectionOf(TODAY.plusDays(1), TODAY));       // đồng hồ máy lệch: không coi là hôm nay
        assertEquals("Thứ 2, 05/10", HistoryRows.olderTitle(LocalDate.of(2026, 10, 5)));
        assertEquals("Chủ nhật", HistoryRows.weekdayName(DayOfWeek.SUNDAY));
        assertEquals("Thứ 7", HistoryRows.weekdayName(DayOfWeek.SATURDAY));
    }
}
