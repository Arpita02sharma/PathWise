package com.pathwise.dto;

public record SkillGapResponse(Integer skillId, String skillName, boolean assessed,
                               int currentLevel, Integer requiredLevel, Integer gap) {

    public static SkillGapResponse from(Integer id, String name, boolean assessed,
                                        int current, Integer required) {
        // Attempts outside the saved career have no target or gap.
        Integer gap = required == null ? null : Math.max(required - current, 0);
        return new SkillGapResponse(id, name, assessed, current, required, gap);
    }
}
