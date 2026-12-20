package com.pathwise.dto;

import java.time.Instant;
import java.util.List;

// Only a successful submission returns this detail. History uses AssessmentResponse.
public record AssessmentResultResponse(
        Integer resultId, AssessmentResponse.UserInfo user, AssessmentResponse.SkillInfo skill,
        Integer skillLevel, Instant attemptedAt, int correctCount, List<AnswerReview> review) {

    public record AnswerReview(Integer questionId, String question, String selectedAnswer,
                               String correctAnswer, boolean correct) {}

    public AssessmentResultResponse(AssessmentResponse saved, int correctCount, List<AnswerReview> review) {
        this(saved.resultId(), saved.user(), saved.skill(), saved.skillLevel(), saved.attemptedAt(),
                correctCount, List.copyOf(review));
    }
}
