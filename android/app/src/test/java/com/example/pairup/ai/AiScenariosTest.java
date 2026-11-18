package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.example.pairup.R;
import com.example.pairup.home.HomeTopic;
import com.example.pairup.network.ApiModels.AiScenario;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Test;

public class AiScenariosTest {

    private static AiScenario scenario(String id, String title, String level, String minutes, String... goals) {
        AiScenario s = new AiScenario();
        s.id = id;
        s.title = title;
        s.level = level;
        s.estimatedMinutes = minutes;
        s.goals = Arrays.asList(goals);
        return s;
    }

    @After
    public void tearDown() {
        AiScenarios.clear();
    }

    @Test
    public void cefrMapsToThreeLevels() {
        assertEquals(HomeTopic.Level.EASY, AiScenarios.levelOf("A1"));
        assertEquals(HomeTopic.Level.EASY, AiScenarios.levelOf("A2"));
        assertEquals(HomeTopic.Level.MEDIUM, AiScenarios.levelOf("B1"));
        assertEquals(HomeTopic.Level.MEDIUM, AiScenarios.levelOf("b2"));
        assertEquals(HomeTopic.Level.HARD, AiScenarios.levelOf("C1"));
        assertEquals(HomeTopic.Level.HARD, AiScenarios.levelOf("C2"));
        assertEquals(HomeTopic.Level.EASY, AiScenarios.levelOf(null));
        assertEquals(HomeTopic.Level.EASY, AiScenarios.levelOf(""));
    }

    @Test
    public void minutesLabelHasDefault() {
        assertEquals("5-10 minutes", AiScenarios.minutesLabel("5-10"));
        assertEquals("15-20 minutes", AiScenarios.minutesLabel(" 15-20 "));
        assertEquals("5-10 minutes", AiScenarios.minutesLabel(null));
        assertEquals("5-10 minutes", AiScenarios.minutesLabel(" "));
    }

    @Test
    public void knownScenariosHaveTheirOwnImage() {
        assertEquals(R.drawable.img_home_topic_food, AiScenarios.imageFor(scenario("ordering_food", "x", "A2", "5", "TRAVEL")));
        assertEquals(R.drawable.img_home_topic_directions, AiScenarios.imageFor(scenario("giving_directions", "x", "A2", "5", "DAILY")));
        assertEquals(R.drawable.img_home_topic_interview, AiScenarios.imageFor(scenario("job_interview", "x", "B1", "5", "DAILY")));
        assertEquals(R.drawable.img_home_topic_shopping, AiScenarios.imageFor(scenario("shopping_for_clothes", "x", "A2", "5", "WORK")));
        assertEquals(R.drawable.img_home_topic_environment, AiScenarios.imageFor(scenario("discussing_current_affairs", "x", "C1", "5", "DAILY")));
    }

    @Test
    public void otherScenariosPickTheImageByFirstGoal() {
        assertEquals(R.drawable.img_home_topic_food, AiScenarios.imageFor(scenario("a", "x", "A2", "5", "DAILY", "WORK")));
        assertEquals(R.drawable.img_home_topic_directions, AiScenarios.imageFor(scenario("a", "x", "A2", "5", "TRAVEL")));
        assertEquals(R.drawable.img_home_topic_interview, AiScenarios.imageFor(scenario("a", "x", "A2", "5", "WORK", "DAILY")));
        assertEquals(R.drawable.img_home_topic_environment, AiScenarios.imageFor(scenario("a", "x", "A2", "5", "EXAM")));
        assertEquals(R.drawable.img_home_topic_shopping, AiScenarios.imageFor(scenario("a", "x", "A2", "5", "FUN")));
        // thiếu mục tiêu: ảnh mặc định, không lỗi
        assertEquals(R.drawable.img_home_topic_food, AiScenarios.imageFor(scenario("a", "x", "A2", "5")));
        AiScenario noGoals = scenario("a", "x", "A2", "5");
        noGoals.goals = null;
        assertEquals(R.drawable.img_home_topic_food, AiScenarios.imageFor(noGoals));
    }

    @Test
    public void toHomeTopicKeepsIdTitleLevelAndMinutes() {
        HomeTopic topic = AiScenarios.toHomeTopic(scenario("job_interview", "Job interview", "B2", "10-15", "WORK"));
        assertEquals("job_interview", topic.getId());
        assertEquals("Job interview", topic.getName());
        assertEquals(HomeTopic.Level.MEDIUM, topic.getLevel());
        assertEquals("10-15 minutes", topic.getMinutesLabel());
        assertEquals(R.drawable.img_home_topic_interview, topic.getImageRes());
    }

    @Test
    public void toHomeTopicsSkipsBrokenItemsAndAcceptsNull() {
        List<AiScenario> list = Arrays.asList(scenario("a", "A", "A1", "5"), null, scenario(null, "B", "A1", "5"), scenario("c", "C", "C1", "5"));
        List<HomeTopic> topics = AiScenarios.toHomeTopics(list);
        assertEquals(2, topics.size());
        assertEquals("a", topics.get(0).getId());
        assertEquals("c", topics.get(1).getId());
        assertTrue(AiScenarios.toHomeTopics(null).isEmpty());
        assertTrue(AiScenarios.toHomeTopics(Collections.emptyList()).isEmpty());
    }

    @Test
    public void cacheRemembersAndOverwritesById() {
        assertNull(AiScenarios.find("a"));
        assertNull(AiScenarios.find(null));
        AiScenario first = scenario("a", "First", "A1", "5");
        AiScenarios.remember(Arrays.asList(first, null, scenario(null, "x", "A1", "5")));
        assertSame(first, AiScenarios.find("a"));
        AiScenario second = scenario("a", "Second", "A1", "5");
        AiScenarios.remember(Collections.singletonList(second));
        assertNotNull(AiScenarios.find("a"));
        assertEquals("Second", AiScenarios.find("a").title);
        AiScenarios.remember(null);
        assertEquals("Second", AiScenarios.find("a").title);
    }
}
