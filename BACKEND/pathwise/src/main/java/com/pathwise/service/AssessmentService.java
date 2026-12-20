package com.pathwise.service;

import com.pathwise.dto.AssessmentResponse;
import com.pathwise.dto.AssessmentResultResponse;
import com.pathwise.dto.AssessmentResultResponse.AnswerReview;
import com.pathwise.dto.AssessmentSubmission;
import com.pathwise.entity.Assessment;
import com.pathwise.entity.Question;
import com.pathwise.entity.RoleSkillId;
import com.pathwise.entity.Skill;
import com.pathwise.entity.User;
import com.pathwise.repository.AssessmentRepository;
import com.pathwise.repository.QuestionRepository;
import com.pathwise.repository.RoleSkillRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class AssessmentService {

    private final AssessmentRepository assessmentRepository;
    private final QuestionRepository questionRepository;
    private final RoleSkillRepository roleSkillRepository;
    private final UserService userService;

    public AssessmentService(
            AssessmentRepository assessmentRepository,
            QuestionRepository questionRepository,
            RoleSkillRepository roleSkillRepository,
            UserService userService) {

        this.assessmentRepository = assessmentRepository;
        this.questionRepository = questionRepository;
        this.roleSkillRepository = roleSkillRepository;
        this.userService = userService;
    }

    @Transactional
    public AssessmentResultResponse submitAssessment(AssessmentSubmission submission) {

        Integer careerId = userService.requireCareerId(submission.getUserId(), null);
        if (!roleSkillRepository.existsById(new RoleSkillId(careerId, submission.getSkillId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a skill required for your career.");
        }

        List<Question> questions = questionRepository
                .findTop10BySkill_SkillIdOrderByQuestionIdAsc(submission.getSkillId());

        if (questions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No questions available for this skill.");
        }

        if (submission.getAnswers() == null ||
                submission.getAnswers().size() != questions.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Please answer all questions.");
        }

        int correctAnswers = 0;
        List<AnswerReview> review = new ArrayList<>();

        for (int i = 0; i < questions.size(); i++) {
            Question question = questions.get(i);
            String selected = submission.getAnswers().get(i).toUpperCase(Locale.ROOT);
            String key = question.getCorrectAnswer();
            if (key == null || !key.matches("[A-Da-d]")) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Assessment could not be scored.");
            }
            boolean correct = selected.equalsIgnoreCase(key);
            if (correct) correctAnswers++;
            review.add(new AnswerReview(question.getQuestionId(), question.getQuestion(),
                    selected, key.toUpperCase(Locale.ROOT), correct));
        }

        int skillLevel = (correctAnswers * 100) / questions.size();

        User user = new User();
        user.setUserId(submission.getUserId());

        Skill skill = questions.getFirst().getSkill();

        Assessment assessment = new Assessment();
        assessment.setUser(user);
        assessment.setSkill(skill);
        assessment.setSkillLevel(skillLevel);

        assessment.setAttemptedAt(LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS));

        Assessment saved = assessmentRepository.save(assessment);
        return new AssessmentResultResponse(AssessmentResponse.from(saved), correctAnswers, review);
    }

    public List<Assessment> getUserAssessments(Integer userId) {
        return assessmentRepository.findByUser_UserIdOrderByAttemptedAtAscResultIdAsc(userId);
    }

    public Assessment getAssessmentById(Integer id) {
        return assessmentRepository.findById(id).orElse(null);
    }
}
