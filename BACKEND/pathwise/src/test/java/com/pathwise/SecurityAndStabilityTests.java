package com.pathwise;

import com.pathwise.config.JwtConfig;
import com.pathwise.config.SecurityConfig;
import com.pathwise.controller.*;
import com.pathwise.entity.*;
import com.pathwise.exception.GlobalExceptionHandler;
import com.pathwise.repository.*;
import com.pathwise.repository.AssessmentRepository.LatestScore;
import com.pathwise.service.*;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Load only MVC, the real security chain and business code. No Boot startup, JPA or datasource.
@SpringJUnitWebConfig(SecurityAndStabilityTests.WebConfig.class)
class SecurityAndStabilityTests {

    @TestConfiguration
    @EnableWebMvc
    @Import({CorsConfig.class, SecurityConfig.class, JwtConfig.class, JwtService.class,
            PasswordEncoderConfig.class, GlobalExceptionHandler.class,
            UserController.class, UserService.class, CareerRoleController.class, CareerRoleService.class,
            QuestionController.class, QuestionService.class, AssessmentController.class, AssessmentService.class,
            RoadmapController.class, RoadmapService.class, SkillGapController.class, SkillGapService.class,
            ProjectController.class, ProjectService.class, SkillController.class, SkillService.class,
            RoleSkillController.class, RoleSkillService.class})
    static class WebConfig {}

    @DynamicPropertySource
    static void signingKey(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        registry.add("pathwise.jwt.secret", () -> Base64.getEncoder().encodeToString(key));
    }

    @MockitoBean UserRepository users;
    @MockitoBean CareerRoleRepository careers;
    @MockitoBean QuestionRepository questions;
    @MockitoBean AssessmentRepository assessments;
    @MockitoBean RoadmapRepository roadmaps;
    @MockitoBean RoleSkillRepository requirements;
    @MockitoBean SkillRepository skills;
    @MockitoBean ProjectRepository projects;

    @Autowired JwtService tokens;
    @Autowired JwtEncoder encoder;
    @Autowired JwtDecoder decoder;
    @Autowired PasswordEncoder passwords;

    private MockMvc mvc;
    private String bearer;
    private final User student = new User();
    private final CareerRole career = new CareerRole();
    private final Skill skill = new Skill();

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        career.setCareerId(2);
        career.setCareerName("Backend");
        student.setUserId(7);
        student.setEmail("student@example.invalid");
        student.setCareer(career);
        skill.setSkillId(3);
        skill.setSkillName("Java");
        when(users.findById(7)).thenReturn(Optional.of(student));
        bearer = "Bearer " + tokens.generateToken(student);
    }

    @Test
    void validTokenAllowsOnlyOwnProfile() throws Exception {
        Jwt jwt = decoder.decode(bearer.substring(7));
        assertEquals(3600, jwt.getExpiresAt().getEpochSecond() - jwt.getIssuedAt().getEpochSecond());
        assertFalse(jwt.hasClaim("email"));
        mvc.perform(get("/api/users/7").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(7))
                .andExpect(jsonPath("$.password").doesNotExist());
        mvc.perform(get("/api/users/8").header("Authorization", bearer)).andExpect(status().isForbidden());
    }

    @Test
    void missingMalformedAndChangedSignatureReturnUnauthorized() throws Exception {
        mvc.perform(get("/api/users/7")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/7").header("Authorization", "Bearer malformed"))
                .andExpect(status().isUnauthorized());
        int start = bearer.lastIndexOf('.') + 1;
        String changed = bearer.substring(0, start) + (bearer.charAt(start) == 'A' ? 'B' : 'A')
                + bearer.substring(start + 1);
        mvc.perform(get("/api/users/7").header("Authorization", changed))
                .andExpect(status().isUnauthorized());
    }

    private String signed(String issuer, String subject, Instant expiry) {
        var claims = JwtClaimsSet.builder().issuer(issuer).subject(subject)
                .issuedAt(Instant.now().minusSeconds(3601));
        if (expiry != null) claims.expiresAt(expiry);
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    @Test
    void sameSignedTokenStopsWorkingAtItsDeadline() throws Exception {
        Instant expiry = Instant.now().plusSeconds(3);
        String shortLived = signed("pathwise", "7", expiry);
        mvc.perform(get("/api/users/7").header("Authorization", shortLived))
                .andExpect(status().isOk());
        Thread.sleep(Duration.between(Instant.now(), expiry).plusMillis(50));
        mvc.perform(get("/api/users/7").header("Authorization", shortLived))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsActuallyExpiredOrIncompleteSignedTokens() throws Exception {
        Instant future = Instant.now().plusSeconds(600);
        for (String invalid : List.of(signed("pathwise", "7", Instant.now().minusSeconds(1)),
                signed("pathwise", "7", null), signed("other", "7", future),
                signed("pathwise", "invalid", future))) {
            mvc.perform(get("/api/users/7").header("Authorization", invalid))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void careerCatalogAndLocalPreflightStayPublicButWritesAreDenied() throws Exception {
        when(careers.findAll()).thenReturn(List.of(career));
        when(careers.findById(2)).thenReturn(Optional.of(career));
        mvc.perform(get("/api/careers")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].careerId").value(2));
        mvc.perform(get("/api/careers/2")).andExpect(status().isOk());
        for (String origin : List.of("http://localhost:5500", "http://127.0.0.1:5500")) {
            mvc.perform(options("/api/assessments").header("Origin", origin)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "authorization,content-type"))
                    .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
        }
        mvc.perform(options("/api/assessments").header("Origin", "https://example.invalid")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        for (String path : List.of("careers", "skills", "role-skills", "projects", "questions", "roadmaps")) {
            mvc.perform(post("/api/" + path).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        mvc.perform(delete("/api/careers/2").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/7").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(put("/api/roadmaps/1/status").header("Authorization", bearer)).andExpect(status().isForbidden());
    }

    @Test
    void existingShortPasswordStillWorksAndLoginErrorsRevealNoAccountDetails() throws Exception {
        String password = UUID.randomUUID().toString().substring(0, 7);
        student.setPassword(passwords.encode(password));
        when(users.findByEmail(student.getEmail())).thenReturn(Optional.of(student));
        String login = """
                {"email":"  %s  ","password":"%s"}
                """;
        mvc.perform(post("/api/users/login").contentType(APPLICATION_JSON)
                        .content(login.formatted(student.getEmail(), password)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist());
        for (String email : List.of(student.getEmail(), "unknown@example.invalid")) {
            mvc.perform(post("/api/users/login").contentType(APPLICATION_JSON)
                            .content(login.formatted(email, UUID.randomUUID())))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid email or password"))
                    .andExpect(jsonPath("$.userId").doesNotExist())
                    .andExpect(jsonPath("$.password").doesNotExist())
                    .andExpect(jsonPath("$.token").doesNotExist());
        }
        verify(users, never()).save(any());
    }

    @Test
    void registrationHashesPasswordAndLoginReturnsATokenWithoutPassword() throws Exception {
        String password = UUID.randomUUID().toString();
        String body = """
                {"name":"Student","email":"student@example.invalid","password":"%s","careerId":2}
                """.formatted(password);
        when(careers.findById(2)).thenReturn(Optional.of(career));
        when(users.save(any(User.class))).thenAnswer(call -> {
            User user = call.getArgument(0);
            user.setUserId(7);
            assertTrue(passwords.matches(password, user.getPassword()));
            when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
            return user;
        });
        mvc.perform(post("/api/users").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.careerName").value("Backend"));
        String login = """
                {"email":"student@example.invalid","password":"%s"}
                """.formatted(password);
        mvc.perform(post("/api/users/login").contentType(APPLICATION_JSON).content(login))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist());
        mvc.perform(post("/api/users/login").contentType(APPLICATION_JSON)
                        .content(login.replace(password, UUID.randomUUID().toString())))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.token").doesNotExist());
        when(users.existsByEmail(student.getEmail())).thenReturn(true);
        mvc.perform(post("/api/users").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRegistrationAndMalformedLoginAreRejectedWithoutSaving() throws Exception {
        when(careers.findById(2)).thenReturn(Optional.of(career));
        String valid = """
                {"name":"Student","email":"student@example.invalid","password":"%s","careerId":2}
                """.formatted(UUID.randomUUID());
        for (String body : List.of(valid.replace("Student", " "),
                valid.replace("student@example.invalid", "invalid"),
                valid.replace("\"careerId\":2", "\"careerId\":null"),
                valid.replace("\"careerId\":2", "\"careerId\":99"),
                valid.replace("}", ",\"semester\":13}"),
                valid.replace("}", ",\"learningHours\":0}"),
                valid.replaceFirst("[0-9a-f-]{36}", "x"),
                valid.replaceFirst("[0-9a-f-]{36}", "é".repeat(37)))) {
            mvc.perform(post("/api/users").contentType(APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        for (String body : List.of("{", "{}", """
                {"email":"student@example.invalid","password":" "}
                """, """
                {"email":"student@example.invalid","password":"%s"}
                """.formatted("é".repeat(37)))) {
            mvc.perform(post("/api/users/login").contentType(APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(users, never()).save(any());
    }

    @Test
    void protectedListsRequireAuthenticationAndRejectOtherUsers() throws Exception {
        for (String path : List.of("assessments", "skills", "role-skills", "questions", "roadmaps",
                "skill-gaps", "skill-gaps/readiness", "projects/recommend", "roadmaps/progress")) {
            mvc.perform(get("/api/" + path)).andExpect(status().isUnauthorized());
        }
        for (String path : List.of("skill-gaps", "skill-gaps/full", "skill-gaps/readiness",
                "roadmaps", "roadmaps/progress", "projects/recommend")) {
            mvc.perform(get("/api/" + path + "?userId=8&careerId=2").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/" + path + "?userId=7&careerId=9").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/roadmaps/generate?userId=8&careerId=2").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/roadmaps/generate?userId=7&careerId=9").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        verifyNoInteractions(roadmaps);
    }

    private Assessment result(Skill assessed, int level) {
        Assessment result = new Assessment();
        result.setUser(student);
        result.setSkill(assessed);
        result.setSkillLevel(level);
        return result;
    }

    private LatestScore latest(Skill assessed, int level) {
        return new LatestScore(assessed.getSkillId(), assessed.getSkillName(), level);
    }

    private RoleSkill target(int id, int level) {
        RoleSkill target = new RoleSkill();
        target.setCareerId(2);
        target.setSkillId(id);
        target.setRequiredLevel(level);
        return target;
    }

    @Test
    void readinessCapsEachLatestScoreAndKeepsMissingSkillsOffTheRoadmap() throws Exception {
        Skill sql = new Skill();
        sql.setSkillId(4);
        sql.setSkillName("SQL");
        Skill unrelated = new Skill();
        unrelated.setSkillId(9);
        when(requirements.findByCareerId(2)).thenReturn(List.of(target(3, 80), target(4, 70)));
        when(skills.findAllById(List.of(4))).thenReturn(List.of(sql));
        when(assessments.findLatestScores(7)).thenReturn(List.of(latest(skill, 100), latest(unrelated, 90)));

        String params = "?userId=7&careerId=2";
        mvc.perform(get("/api/skill-gaps/readiness" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readinessPercentage").value(53.3))
                .andExpect(jsonPath("$.earnedPoints").value(80)).andExpect(jsonPath("$.requiredPoints").value(150))
                .andExpect(jsonPath("$.assessedCount").value(1)).andExpect(jsonPath("$.unassessedCount").value(1))
                .andExpect(jsonPath("$.gapCount").value(1)).andExpect(jsonPath("$.skills.length()").value(2))
                .andExpect(jsonPath("$.skills[0].skillName").value("SQL"))
                .andExpect(jsonPath("$.skills[0].assessed").value(false))
                .andExpect(jsonPath("$.skills[0].currentLevel").value(0))
                .andExpect(jsonPath("$.skills[0].gap").value(70))
                .andExpect(jsonPath("$.skills[1].currentLevel").value(100))
                .andExpect(jsonPath("$.skills[1].gap").value(0))
                .andExpect(jsonPath("$..correctAnswer").doesNotExist());
        mvc.perform(get("/api/skill-gaps/full" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[2].assessed").value(false)).andExpect(jsonPath("$[2].gap").value(70));
        mvc.perform(get("/api/roadmaps/progress" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(content().string("100.0"));
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        verifyNoInteractions(roadmaps, projects);
        verify(assessments, never()).save(any());
    }

    @Test
    void readinessDistinguishesZeroAttemptsFromZeroScoresAndOrdersTiedGaps() throws Exception {
        Skill sql = new Skill();
        sql.setSkillId(4);
        sql.setSkillName("SQL");
        when(requirements.findByCareerId(2)).thenReturn(List.of(target(4, 70), target(3, 70)));
        when(skills.findAllById(List.of(3, 4))).thenReturn(List.of(sql, skill));
        when(skills.findAllById(List.of(4))).thenReturn(List.of(sql));
        when(assessments.findLatestScores(7))
                .thenReturn(List.of()).thenReturn(List.of(latest(skill, 0)))
                .thenReturn(List.of(latest(skill, 70), latest(sql, 80)));
        String endpoint = "/api/skill-gaps/readiness?userId=7&careerId=2";
        mvc.perform(get(endpoint).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readinessPercentage").value(0.0))
                .andExpect(jsonPath("$.assessedCount").value(0)).andExpect(jsonPath("$.unassessedCount").value(2))
                .andExpect(jsonPath("$.gapCount").value(2)).andExpect(jsonPath("$.skills[0].skillId").value(3));
        mvc.perform(get(endpoint).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readinessPercentage").value(0.0))
                .andExpect(jsonPath("$.skills[0].assessed").value(true))
                .andExpect(jsonPath("$.skills[1].assessed").value(false))
                .andExpect(jsonPath("$.gapCount").value(2));
        mvc.perform(get(endpoint).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readinessPercentage").value(100.0))
                .andExpect(jsonPath("$.gapCount").value(0)).andExpect(jsonPath("$.unassessedCount").value(0));
    }

    @Test
    void readinessIsUnavailableWithoutPositiveTargets() throws Exception {
        when(requirements.findByCareerId(2)).thenReturn(List.of()).thenReturn(List.of(target(3, 0)));
        when(assessments.findLatestScores(7)).thenReturn(List.of(latest(skill, 50)));
        for (int count : List.of(0, 1)) {
            mvc.perform(get("/api/skill-gaps/readiness?userId=7&careerId=2").header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.readinessPercentage").doesNotExist())
                    .andExpect(jsonPath("$.skills.length()").value(count))
                    .andExpect(jsonPath("$.requiredPoints").value(0)).andExpect(jsonPath("$.gapCount").value(0));
        }
    }

    @Test
    void otherStudentsResultsAndRoadmapsStayPrivate() throws Exception {
        User other = new User();
        other.setUserId(8);
        Assessment assessment = result(skill, 90);
        assessment.setUser(other);
        Roadmap roadmap = new Roadmap();
        roadmap.setUser(other);
        when(assessments.findById(4)).thenReturn(Optional.of(assessment));
        when(roadmaps.findById(4)).thenReturn(Optional.of(roadmap));
        mvc.perform(get("/api/assessments/4").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/roadmaps/4").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(post("/api/assessments").header("Authorization", bearer).contentType(APPLICATION_JSON)
                        .content("""
                                {"userId":8,"skillId":3,"answers":["A"]}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.review").doesNotExist());
        verify(assessments, never()).save(any());
    }

    @Test
    void onlyAssignedSkillsAndCompleteValidAnswersCanBeScored() throws Exception {
        String submission = """
                {"userId":7,"skillId":3,"answers":["A","B"]}
                """;
        mvc.perform(post("/api/assessments").header("Authorization", bearer)
                        .contentType(APPLICATION_JSON).content(submission)).andExpect(status().isBadRequest());
        verifyNoInteractions(questions);
        when(requirements.existsById(new RoleSkillId(2, 3))).thenReturn(true);
        Question question = new Question();
        question.setQuestionId(12);
        question.setQuestion("Sample question");
        question.setSkill(skill);
        question.setCorrectAnswer("A");
        when(questions.findTop10BySkill_SkillIdOrderByQuestionIdAsc(3)).thenReturn(List.of(question, question));
        when(questions.findAllByOrderByQuestionIdAsc()).thenReturn(List.of(question));
        when(questions.findById(12)).thenReturn(Optional.of(question));
        mvc.perform(get("/api/questions").header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].skillId").value(3)).andExpect(jsonPath("$[0].correctAnswer").doesNotExist());
        mvc.perform(get("/api/questions/12").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correctAnswer").doesNotExist());
        for (String invalid : List.of(submission.replace("B", "Z"), submission.replace("\"B\"", "null"),
                submission.replace(",\"B\"", ""))) {
            mvc.perform(post("/api/assessments").header("Authorization", bearer)
                            .contentType(APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.review").doesNotExist())
                    .andExpect(jsonPath("$..correctAnswer").doesNotExist());
        }
        verify(assessments, never()).save(any());
        when(assessments.save(any(Assessment.class))).thenAnswer(call -> call.getArgument(0));
        mvc.perform(post("/api/assessments").header("Authorization", bearer)
                        .contentType(APPLICATION_JSON).content(submission))
                .andExpect(status().isOk()).andExpect(jsonPath("$.skillLevel").value(50))
                .andExpect(jsonPath("$.attemptedAt").isString())
                .andExpect(jsonPath("$.correctCount").value(1))
                .andExpect(jsonPath("$.review.length()").value(2))
                .andExpect(jsonPath("$.review[0].questionId").value(12))
                .andExpect(jsonPath("$.review[0].correct").value(true))
                .andExpect(jsonPath("$.review[1].correct").value(false))
                .andExpect(jsonPath("$.review[1].selectedAnswer").value("B"))
                .andExpect(jsonPath("$.review[1].correctAnswer").value("A"))
                .andExpect(jsonPath("$.review[1].explanation").doesNotExist())
                .andExpect(jsonPath("$.user.userId").value(7)).andExpect(jsonPath("$.user.password").doesNotExist());
        verify(assessments).save(any());
    }

    @Test
    void historyAndIndividualAttemptsNeverIncludeReviewData() throws Exception {
        Assessment old = result(skill, 0);
        old.setResultId(5);
        Assessment recent = result(skill, 60);
        recent.setResultId(6);
        recent.setAttemptedAt(java.time.LocalDateTime.parse("2026-12-18T12:00:00.123456"));
        when(assessments.findByUser_UserIdOrderByAttemptedAtAscResultIdAsc(7))
                .thenReturn(List.of(old, recent));
        when(assessments.findById(6)).thenReturn(Optional.of(recent));
        mvc.perform(get("/api/assessments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/assessments?userId=8").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].attemptedAt").doesNotExist())
                .andExpect(jsonPath("$[1].attemptedAt").value("2026-12-18T12:00:00.123456Z"))
                .andExpect(jsonPath("$[1].user.userId").value(7))
                .andExpect(jsonPath("$..review").doesNotExist())
                .andExpect(jsonPath("$..correctAnswer").doesNotExist());
        mvc.perform(get("/api/assessments/6").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.skillLevel").value(60))
                .andExpect(jsonPath("$.review").doesNotExist())
                .andExpect(jsonPath("$.selectedAnswer").doesNotExist());
        verify(assessments, never()).findAll();
    }

    @Test
    void roadmapReadsUseLatestScoresWithoutChangingStoredEntities() throws Exception {
        RoleSkill target = new RoleSkill();
        target.setSkillId(3);
        target.setRequiredLevel(80);
        Skill unrelated = new Skill();
        unrelated.setSkillId(9);
        when(requirements.findByCareerId(2)).thenReturn(List.of(target));
        when(assessments.findByUser_UserIdOrderByAttemptedAtAscResultIdAsc(7))
                .thenReturn(List.of(result(skill, 50), result(unrelated, 20), result(skill, 80)));
        when(assessments.findLatestScores(7)).thenReturn(List.of(latest(skill, 80), latest(unrelated, 20)));
        Roadmap previous = new Roadmap();
        previous.setRoadmapId(42);
        previous.setSkill(skill);
        previous.setCurrentLevel(50);
        previous.setStatus("IN_PROGRESS");
        when(roadmaps.findByUser_UserIdAndSkill_SkillIdIn(7, List.of(3))).thenReturn(List.of(previous));

        for (String suffix : List.of("", "?userId=7&careerId=2")) {
            mvc.perform(get("/api/roadmaps" + suffix).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].roadmapId").value(42))
                    .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                    .andExpect(jsonPath("$[0].currentLevel").value(80));
        }
        for (String suffix : List.of("", "&careerId=2")) {
            mvc.perform(get("/api/roadmaps/progress?userId=7" + suffix).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(content().string("100.0"));
        }
        assertEquals(50, previous.getCurrentLevel());
        assertEquals("IN_PROGRESS", previous.getStatus());
        verify(roadmaps, times(2)).findByUser_UserIdAndSkill_SkillIdIn(7, List.of(3));
        verifyNoMoreInteractions(roadmaps);
        mvc.perform(get("/api/projects/recommend?userId=7&careerId=2").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        verifyNoInteractions(projects);
        mvc.perform(get("/api/assessments").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].user.email").doesNotExist())
                .andExpect(jsonPath("$[0].user.password").doesNotExist());
        verify(assessments, never()).findAll();
    }

    @Test
    void weakSkillHasReadOnlyPreviewAndMatchingProjectsBeforeExplicitGeneration() throws Exception {
        RoleSkill target = new RoleSkill();
        target.setSkillId(3);
        target.setRequiredLevel(80);
        when(requirements.findByCareerId(2)).thenReturn(List.of(target));
        when(assessments.findLatestScores(7)).thenReturn(List.of(latest(skill, 40)));
        when(skills.findAllById(List.of(3))).thenReturn(List.of(skill));
        Project beginner = new Project();
        beginner.setSkill(skill);
        beginner.setDifficulty("Beginner");
        Project intermediate = new Project();
        intermediate.setSkill(skill);
        intermediate.setDifficulty("Intermediate");
        when(projects.findBySkill_SkillIdIn(List.of(3))).thenReturn(List.of(beginner, intermediate));
        mvc.perform(get("/api/projects/recommend?userId=7&careerId=2").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].difficulty").value("Beginner"));
        mvc.perform(get("/api/roadmaps?userId=7&careerId=2").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("IN_PROGRESS"));
        verify(roadmaps, never()).save(any());
        verify(roadmaps, never()).saveAll(anyList());
        when(roadmaps.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));
        mvc.perform(post("/api/roadmaps/generate?userId=7&careerId=2").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].targetLevel").value(80));
        verify(roadmaps).saveAll(anyList());
    }

    @Test
    void latestScoreAtSixtySelectsIntermediateProjectsOnlyForTheSavedCareer() throws Exception {
        RoleSkill target = new RoleSkill();
        target.setSkillId(3);
        target.setRequiredLevel(80);
        Skill unrelated = new Skill();
        unrelated.setSkillId(9);
        when(requirements.findByCareerId(2)).thenReturn(List.of(target));
        when(assessments.findLatestScores(7)).thenReturn(List.of(latest(skill, 60), latest(unrelated, 20)));
        Project beginner = new Project();
        beginner.setSkill(skill);
        beginner.setDifficulty("Beginner");
        Project intermediate = new Project();
        intermediate.setSkill(skill);
        intermediate.setDifficulty("Intermediate");
        when(projects.findBySkill_SkillIdIn(List.of(3))).thenReturn(List.of(beginner, intermediate));

        String params = "?userId=7&careerId=2";
        mvc.perform(get("/api/skill-gaps/full" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].skillId").value(9))
                .andExpect(jsonPath("$[1].requiredLevel").doesNotExist())
                .andExpect(jsonPath("$[1].gap").doesNotExist());
        mvc.perform(get("/api/skill-gaps" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].skillId").value(3)).andExpect(jsonPath("$[0].gap").value(20));
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].difficulty").value("Intermediate"));
        verify(projects).findBySkill_SkillIdIn(List.of(3));
        verifyNoMoreInteractions(projects);
        verifyNoInteractions(roadmaps);
        verify(assessments, never()).save(any());
    }

    @Test
    void invalidParametersReturnSafeErrorsBeforeAnyLookup() throws Exception {
        for (String path : List.of("skill-gaps?userId=7", "projects/recommend?userId=7&careerId=invalid",
                "projects/invalid", "roadmaps/progress?userId=invalid")) {
            mvc.perform(get("/api/" + path).header("Authorization", bearer))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Missing or invalid request parameter"))
                    .andExpect(jsonPath("$.trace").doesNotExist());
        }
        verifyNoInteractions(users, projects, roadmaps, assessments);
    }

    @Test
    void catalogReadsRetainTheFrontendFields() throws Exception {
        when(skills.findAll()).thenReturn(List.of(skill));
        when(skills.findById(3)).thenReturn(Optional.of(skill));
        when(requirements.findAll()).thenReturn(List.of(target(3, 80)));
        mvc.perform(get("/api/skills").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].skillName").value("Java"));
        mvc.perform(get("/api/skills/3").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.skillId").value(3));
        mvc.perform(get("/api/role-skills").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].careerId").value(2))
                .andExpect(jsonPath("$[0].skillId").value(3))
                .andExpect(jsonPath("$[0].requiredLevel").value(80));

        Project project = new Project();
        project.setProjectId(5);
        project.setProjectName("Library");
        project.setProjectDescription("Track books");
        project.setDifficulty("Beginner");
        project.setSkill(skill);
        when(projects.findById(5)).thenReturn(Optional.of(project));
        when(projects.findAll()).thenReturn(List.of(project));
        when(projects.findBySkill_SkillIdIn(List.of(3))).thenReturn(List.of(project));
        mvc.perform(get("/api/projects/5").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectId").value(5))
                .andExpect(jsonPath("$.skill.skillId").value(3))
                .andExpect(jsonPath("$.skill.skillName").value("Java"))
                .andExpect(jsonPath("$.projectName").value("Library"))
                .andExpect(jsonPath("$.projectDescription").value("Track books"))
                .andExpect(jsonPath("$.difficulty").value("Beginner"));
        for (String path : List.of("/api/projects", "/api/projects/skill/3")) {
            mvc.perform(get(path).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].projectId").value(5))
                    .andExpect(jsonPath("$[0].skill.skillName").value("Java"));
        }
    }

    @Test
    void multipleSkillsUseBulkReadsAndKeepExistingRoadmapIds() throws Exception {
        Skill sql = new Skill();
        sql.setSkillId(4);
        sql.setSkillName("SQL");
        Skill js = new Skill();
        js.setSkillId(5);
        js.setSkillName("JavaScript");
        when(requirements.findByCareerId(2)).thenReturn(List.of(target(3, 80), target(4, 70), target(5, 60)));
        when(assessments.findLatestScores(7)).thenReturn(
                List.of(latest(sql, 60), latest(skill, 59), latest(js, 80)));
        Project javaProject = new Project();
        javaProject.setSkill(skill);
        javaProject.setDifficulty("Beginner");
        Project sqlProject = new Project();
        sqlProject.setSkill(sql);
        sqlProject.setDifficulty("Intermediate");
        when(projects.findBySkill_SkillIdIn(List.of(4, 3))).thenReturn(List.of(javaProject, sqlProject));
        String params = "?userId=7&careerId=2";
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].skill.skillId").value(4))
                .andExpect(jsonPath("$[1].skill.skillId").value(3));
        verify(projects).findBySkill_SkillIdIn(List.of(4, 3));

        Roadmap saved = new Roadmap();
        saved.setSkill(skill);
        saved.setUser(student);
        saved.setRoadmapId(42);
        when(roadmaps.findByUser_UserIdAndSkill_SkillIdIn(7, List.of(4, 3, 5))).thenReturn(List.of(saved));
        when(skills.findAllById(List.of(4, 5))).thenReturn(List.of(js, sql));
        when(roadmaps.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));
        mvc.perform(post("/api/roadmaps/generate" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].skill.skillName").value("SQL"))
                .andExpect(jsonPath("$[0].user.userId").value(7))
                .andExpect(jsonPath("$[1].roadmapId").value(42))
                .andExpect(jsonPath("$[1].currentLevel").value(59))
                .andExpect(jsonPath("$[2].skill.skillId").value(5))
                .andExpect(jsonPath("$[2].status").value("COMPLETED"));
        verify(roadmaps).findByUser_UserIdAndSkill_SkillIdIn(7, List.of(4, 3, 5));
        verify(skills).findAllById(List.of(4, 5));
        verify(roadmaps).saveAll(anyList());
        verify(assessments, times(2)).findLatestScores(7);
        verifyNoMoreInteractions(projects, roadmaps, skills, assessments);
    }

    @Test
    void noAttemptsSkipProjectAndRoadmapQueries() throws Exception {
        when(requirements.findByCareerId(2)).thenReturn(List.of(target(3, 80)));
        String params = "?userId=7&careerId=2";
        mvc.perform(get("/api/projects/recommend" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/roadmaps" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/api/roadmaps/generate" + params).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        verifyNoInteractions(projects, roadmaps, skills);
    }

    @Test
    void repeatedGenerationUpdatesTheExistingRoadmapAfterReassessment() throws Exception {
        RoleSkill target = new RoleSkill();
        target.setSkillId(3);
        target.setRequiredLevel(80);
        when(requirements.findByCareerId(2)).thenReturn(List.of(target));
        when(assessments.findLatestScores(7)).thenReturn(List.of(latest(skill, 100)));
        Roadmap saved = new Roadmap();
        saved.setRoadmapId(42);
        saved.setSkill(skill);
        saved.setUser(student);
        saved.setCurrentLevel(40);
        when(roadmaps.findByUser_UserIdAndSkill_SkillIdIn(7, List.of(3))).thenReturn(List.of(saved));
        when(roadmaps.saveAll(List.of(saved))).thenReturn(List.of(saved));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/roadmaps/generate?userId=7&careerId=2").header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].roadmapId").value(42))
                    .andExpect(jsonPath("$[0].currentLevel").value(100))
                    .andExpect(jsonPath("$[0].status").value("COMPLETED"));
        }
        verify(roadmaps, times(2)).saveAll(List.of(saved));
        verifyNoInteractions(skills);
    }
}
