package com.pathwise.dto;

import com.pathwise.entity.Project;

public record ProjectResponse(Integer projectId, SkillResponse skill, String projectName,
                              String projectDescription, String difficulty) {
    public static ProjectResponse from(Project project) {
        return new ProjectResponse(project.getProjectId(), SkillResponse.from(project.getSkill()),
                project.getProjectName(), project.getProjectDescription(), project.getDifficulty());
    }
}
