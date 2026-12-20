package com.pathwise.dto;

import com.pathwise.entity.Skill;

public record SkillResponse(Integer skillId, String skillName) {
    public static SkillResponse from(Skill skill) {
        return skill == null ? null : new SkillResponse(skill.getSkillId(), skill.getSkillName());
    }
}
