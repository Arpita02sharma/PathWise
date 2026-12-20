package com.pathwise.dto;

import com.pathwise.entity.Assessment;
import java.time.Instant;
import java.time.ZoneOffset;

// Keep the dashboard's nested IDs without serializing the user's profile.
public record AssessmentResponse(Integer resultId, UserInfo user, SkillInfo skill,
                                 Integer skillLevel, Instant attemptedAt) {
    public record UserInfo(Integer userId) {}
    public record SkillInfo(Integer skillId, String skillName) {}

    public static AssessmentResponse from(Assessment assessment) {
        return new AssessmentResponse(
                assessment.getResultId(),
                new UserInfo(assessment.getUser().getUserId()),
                new SkillInfo(assessment.getSkill().getSkillId(), assessment.getSkill().getSkillName()),
                assessment.getSkillLevel(),
                assessment.getAttemptedAt() == null ? null : assessment.getAttemptedAt().toInstant(ZoneOffset.UTC));
    }
}
