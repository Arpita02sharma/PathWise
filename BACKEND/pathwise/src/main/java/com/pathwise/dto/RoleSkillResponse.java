package com.pathwise.dto;

import com.pathwise.entity.RoleSkill;

public record RoleSkillResponse(Integer careerId, Integer skillId, Integer requiredLevel) {
    public static RoleSkillResponse from(RoleSkill mapping) {
        return new RoleSkillResponse(mapping.getCareerId(), mapping.getSkillId(), mapping.getRequiredLevel());
    }
}
