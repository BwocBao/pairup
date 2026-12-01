package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;

import com.example.pairup.network.ApiModels.AiScenario;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

public class TopicBrowserTest {

    private static AiScenario topic(String id, String title, String level, String minutes, String... goals) {
        AiScenario s = new AiScenario();
        s.id = id;
        s.title = title;
        s.level = level;
        s.estimatedMinutes = minutes;
        s.goals = Arrays.asList(goals);
        return s;
    }

    private final List<AiScenario> all = Arrays.asList(
            topic("interview", "Job interview", "B2", "10-15", "WORK"),
            topic("coffee", "Ordering a coffee", "A1", "3-5", "DAILY", "TRAVEL"),
            topic("airport", "At the airport", "B1", "5-10", "TRAVEL"));

    private static String ids(List<AiScenario> list) {
        return list.stream().map(s -> s.id).collect(Collectors.joining(","));
    }

    private String run(String query, String level, String goal, TopicBrowser.Sort sort) {
        return ids(TopicBrowser.apply(all, query, level, goal, sort));
    }

    @Test
    public void sorts() {
        assertEquals("coffee,airport,interview", run("", null, null, TopicBrowser.Sort.EASY_FIRST));
        assertEquals("interview,airport,coffee", run("", null, null, TopicBrowser.Sort.HARD_FIRST));
        assertEquals("airport,interview,coffee", run("", null, null, TopicBrowser.Sort.NAME));
        assertEquals("coffee,airport,interview", run("", null, null, TopicBrowser.Sort.SHORT_FIRST));
    }

    @Test
    public void filtersCombine() {
        assertEquals("coffee,airport", run("", null, "TRAVEL", TopicBrowser.Sort.EASY_FIRST));
        assertEquals("airport", run("", "B1", "TRAVEL", TopicBrowser.Sort.EASY_FIRST));
        assertEquals("", run("", "C2", null, TopicBrowser.Sort.EASY_FIRST));
        assertEquals("coffee", run("  COFFEE ", null, null, TopicBrowser.Sort.EASY_FIRST));
        assertEquals("", run("coffee", "B1", null, TopicBrowser.Sort.EASY_FIRST));
    }

    @Test
    public void searchesDescriptionToo() {
        all.get(0).learnerGoal = "Talk about your experience";
        assertEquals("interview", run("experience", null, null, TopicBrowser.Sort.NAME));
    }
}
