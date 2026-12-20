package com.pathwise;

import com.pathwise.entity.User;
import com.pathwise.repository.AssessmentRepository;
import com.pathwise.repository.AssessmentRepository.LatestScore;
import com.pathwise.service.JwtService;
import jakarta.persistence.EntityManager;
import jakarta.servlet.Filter;
import org.hibernate.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Only run the full persistence context with an explicitly supplied, isolated test database.
@EnabledIfEnvironmentVariable(named = "PATHWISE_TEST_DB_URL", matches = ".+")
@ActiveProfiles(profiles = "test", inheritProfiles = false)
@SpringBootTest(properties = PathwiseTestServer.CONFIG)
@ContextConfiguration(initializers = PathwiseTestServer.class)
@Transactional
class PathwiseApplicationTests {

    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities;
    @Autowired JsonMapper json;
    private MockMvc mvc;

    @BeforeEach
    void verifyActiveDatabase(@Autowired WebApplicationContext context) {
        PathwiseTestServer.requireTestSettings(context.getEnvironment());
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            PathwiseTestServer.verifyConnection(connection);
            return null;
        });
        entities.unwrap(Session.class).doWork(PathwiseTestServer::verifyConnection);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @Test
    void contextLoads() throws Exception {
        mvc.perform(get("/api/careers")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].careerId").exists());
        mvc.perform(get("/api/assessments")).andExpect(status().isUnauthorized());
        assertEquals(10, jdbc.queryForObject("SELECT COUNT(*) FROM questions WHERE skill_id=1", Integer.class));
    }

    @Test
    @Transactional(readOnly = true)
    void readinessMatchesTestCareerAndLatestAttempts(@Autowired JwtService tokens) throws Exception {
        // The isolation guard verifies this synthetic fixture before each test.
        User fixture = new User();
        fixture.setUserId(1);
        int careerId = jdbc.queryForObject("SELECT career_id FROM users WHERE user_id=1", Integer.class);
        var targets = jdbc.queryForList("""
                SELECT skill_id, required_level FROM role_skills WHERE career_id=?
                """, careerId);
        assertFalse(targets.isEmpty());
        int earned = 0;
        int required = 0;
        int assessed = 0;
        int gaps = 0;
        for (var target : targets) {
            int level = (Integer) target.get("required_level");
            var scores = jdbc.queryForList("""
                    SELECT skill_level FROM assessment_results WHERE user_id=1 AND skill_id=?
                    ORDER BY attempted_at DESC, result_id DESC LIMIT 1
                    """, Integer.class, target.get("skill_id"));
            if (!scores.isEmpty()) assessed++;
            int score = scores.isEmpty() ? 0 : scores.getFirst();
            if (score < level) gaps++;
            earned += Math.min(level, score);
            required += level;
        }
        assertTrue(required > 0);
        mvc.perform(get("/api/skill-gaps/readiness?userId=1&careerId=" + careerId)
                        .header("Authorization", "Bearer " + tokens.generateToken(fixture)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.skills.length()").value(targets.size()))
                .andExpect(jsonPath("$.assessedCount").value(assessed))
                .andExpect(jsonPath("$.unassessedCount").value(targets.size() - assessed))
                .andExpect(jsonPath("$.gapCount").value(gaps))
                .andExpect(jsonPath("$.requiredPoints").value(required))
                .andExpect(jsonPath("$.earnedPoints").value(earned))
                .andExpect(jsonPath("$.readinessPercentage").value(Math.round(earned * 1000.0 / required) / 10.0));
    }

    @Test
    @Transactional(readOnly = true)
    void latestScoresMatchHistory(@Autowired AssessmentRepository assessments) {
        assertEquals(1, jdbc.queryForObject("SELECT @@session.transaction_read_only", Integer.class));
        var users = jdbc.queryForList("SELECT DISTINCT user_id FROM assessment_results", Integer.class);
        assertFalse(users.isEmpty());
        for (Integer userId : users) {
            var expected = new LinkedHashMap<Integer, LatestScore>();
            for (var attempt : assessments.findByUser_UserIdOrderByAttemptedAtAscResultIdAsc(userId)) {
                var skill = attempt.getSkill();
                expected.put(skill.getSkillId(),
                        new LatestScore(skill.getSkillId(), skill.getSkillName(), attempt.getSkillLevel()));
            }
            assertEquals(List.copyOf(expected.values()), assessments.findLatestScores(userId));
        }
    }

    @Test
    @Transactional(readOnly = true)
    void optimizedReadsUseBoundedQueries(@Autowired JwtService tokens) throws Exception {
        assertEquals(1, jdbc.queryForObject("SELECT @@session.transaction_read_only", Integer.class));
        User fixture = new User();
        fixture.setUserId(1);
        String auth = "Bearer " + tokens.generateToken(fixture);
        int careerId = jdbc.queryForObject("SELECT career_id FROM users WHERE user_id=1", Integer.class);
        String params = "?userId=1&careerId=" + careerId;
        var stats = entities.unwrap(Session.class).getSessionFactory().getStatistics();
        boolean previouslyEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            // Clear the persistence context so a previous GET cannot hide extra selects.
            var limits = Map.of("assessments", 1, "questions", 1, "projects", 1,
                    "skill-gaps" + params, 3, "skill-gaps/readiness" + params, 4,
                    "projects/recommend" + params, 4, "roadmaps" + params, 4);
            for (var limit : limits.entrySet()) {
                entities.clear();
                long before = stats.getPrepareStatementCount();
                String url = "/api/" + limit.getKey();
                mvc.perform(get(url).header("Authorization", auth)).andExpect(status().isOk());
                long count = stats.getPrepareStatementCount() - before;
                assertTrue(count > 0 && count <= limit.getValue(), url + " SQL statement count: " + count);
            }
        } finally {
            stats.setStatisticsEnabled(previouslyEnabled);
        }
    }

    @Test
    void registrationThroughReassessmentUsesOnlyTheTestDatabase() throws Exception {
        String email = UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        String account = """
                {"name":"Test Student","email":"%s","password":"%s","careerId":1}
                """.formatted(email, password);
        mvc.perform(post("/api/users").contentType(APPLICATION_JSON).content(account))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.password").doesNotExist());
        flushAndClear();
        mvc.perform(post("/api/users").contentType(APPLICATION_JSON).content(account))
                .andExpect(status().isConflict());

        String login = """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
        var response = mvc.perform(post("/api/users/login").contentType(APPLICATION_JSON).content(login))
                .andExpect(status().isOk()).andExpect(jsonPath("$.password").doesNotExist())
                .andReturn().getResponse();
        var session = json.readTree(response.getContentAsByteArray());
        int user = session.get("userId").asInt();
        String auth = "Bearer " + session.get("token").asString();
        String params = "?userId=" + user + "&careerId=1";
        mvc.perform(get("/api/users/1").header("Authorization", auth)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users/" + user).header("Authorization", auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.careerId").value(1)).andExpect(jsonPath("$.password").doesNotExist());
        mvc.perform(get("/api/questions").header("Authorization", auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].correctAnswer").doesNotExist());

        // Build submissions from the synthetic fixture. The question API has no answer key.
        var answers = jdbc.queryForList(
                "SELECT correct_answer FROM questions WHERE skill_id=1 ORDER BY question_id LIMIT 10", String.class);
        assertEquals(10, answers.size());
        String correct = json.writeValueAsString(answers);
        for (int i = 0; i < 6; i++) {
            answers.set(i, "A".equals(answers.get(i)) ? "B" : "A");
        }
        String weak = json.writeValueAsString(answers);
        String submission = """
                {"userId":%d,"skillId":%d,"answers":%s}
                """;
        mvc.perform(post("/api/assessments").contentType(APPLICATION_JSON).header("Authorization", auth)
                .content(submission.formatted(user, 3, weak))).andExpect(status().isBadRequest());
        Instant before = Instant.now().minusSeconds(1);
        var first = mvc.perform(post("/api/assessments").contentType(APPLICATION_JSON).header("Authorization", auth)
                .content(submission.formatted(user, 1, weak))).andExpect(status().isOk())
                .andExpect(jsonPath("$.skillLevel").value(40))
                .andExpect(jsonPath("$.review.length()").value(10))
                .andExpect(jsonPath("$.correctCount").value(4))
                .andExpect(jsonPath("$.review[0].correct").value(false))
                .andExpect(jsonPath("$.review[9].correct").value(true))
                .andReturn().getResponse();
        flushAndClear();
        var firstResult = json.readTree(first.getContentAsByteArray());
        Instant submitted = Instant.parse(firstResult.get("attemptedAt").asString());
        assertTrue(submitted.isAfter(before) && !submitted.isAfter(Instant.now()));
        assertEquals(submitted.atOffset(ZoneOffset.UTC).toLocalDateTime(), jdbc.queryForObject(
                "SELECT attempted_at FROM assessment_results WHERE result_id=? AND user_id=?",
                LocalDateTime.class, firstResult.get("resultId").asInt(), user));
        mvc.perform(get("/api/skill-gaps" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].gap").value(40));
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].difficulty").value("Beginner"));
        mvc.perform(get("/api/roadmaps" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("IN_PROGRESS"));
        flushAndClear();
        assertEquals(0, countRoadmaps(user));
        mvc.perform(post("/api/roadmaps/generate" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("IN_PROGRESS"));
        flushAndClear();
        assertEquals(1, countRoadmaps(user));

        mvc.perform(post("/api/assessments").contentType(APPLICATION_JSON).header("Authorization", auth)
                .content(submission.formatted(user, 1, correct))).andExpect(status().isOk())
                .andExpect(jsonPath("$.skillLevel").value(100));
        flushAndClear();
        mvc.perform(get("/api/assessments").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].attemptedAt").value(submitted.toString()))
                .andExpect(jsonPath("$[1].skillLevel").value(100))
                .andExpect(jsonPath("$..review").doesNotExist())
                .andExpect(jsonPath("$..correctAnswer").doesNotExist());
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/roadmaps/progress" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(content().string("100.0"));
        flushAndClear();
        assertEquals(40, jdbc.queryForObject("SELECT current_level FROM roadmaps WHERE user_id=?", Integer.class, user));
        mvc.perform(post("/api/roadmaps/generate" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("COMPLETED"));
        flushAndClear();
        assertEquals(1, countRoadmaps(user));
        assertEquals(100, jdbc.queryForObject("SELECT current_level FROM roadmaps WHERE user_id=?", Integer.class, user));

        verifyHistoryOrderAndLatestScore(user, auth, params);
    }

    private void verifyHistoryOrderAndLatestScore(int user, String auth, String params) throws Exception {
        // Rollback-only rows belonging to this test's new user. No existing rows are updated.
        LocalDateTime tie = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(1);
        String insert = "INSERT INTO assessment_results (user_id, skill_id, skill_level, attempted_at) VALUES (?, 1, ?, ?)";
        jdbc.update(insert, user, 70, tie);
        jdbc.update(insert, user, 60, tie);
        jdbc.update(insert, user, 20, tie.minusSeconds(1));
        jdbc.update(insert, user, 10, null);
        jdbc.update(insert, user, 0, null);

        mvc.perform(get("/api/assessments").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].skillLevel").value(10))
                .andExpect(jsonPath("$[0].attemptedAt").doesNotExist())
                .andExpect(jsonPath("$[1].skillLevel").value(0))
                .andExpect(jsonPath("$[4].skillLevel").value(20))
                .andExpect(jsonPath("$[5].skillLevel").value(70))
                .andExpect(jsonPath("$[6].skillLevel").value(60));
        mvc.perform(get("/api/skill-gaps" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].gap").value(20));
        mvc.perform(get("/api/roadmaps" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].currentLevel").value(60));
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].difficulty").value("Intermediate"));
    }

    private void flushAndClear() {
        entities.flush();
        entities.clear();
    }

    private int countRoadmaps(int userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM roadmaps WHERE user_id=?", Integer.class, userId);
    }

}
