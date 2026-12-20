package com.pathwise.dto;

public record RoadmapResponse(
        Integer roadmapId,
        Integer currentLevel,
        Integer targetLevel,
        String learningResource,
        String status,
        SkillInfo skill,
        UserInfo user
) {
    public record SkillInfo(
            Integer skillId,
            String skillName
    ) {}

    public record UserInfo(
            Integer userId
    ) {}
}