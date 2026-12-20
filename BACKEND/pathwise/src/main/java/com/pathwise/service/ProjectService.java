package com.pathwise.service;

import com.pathwise.dto.SkillGapResponse;
import com.pathwise.entity.Project;
import com.pathwise.repository.ProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final SkillGapService skillGapService;

    public ProjectService(ProjectRepository projectRepository, SkillGapService skillGapService) {
        this.projectRepository = projectRepository;
        this.skillGapService = skillGapService;
    }

    @Transactional
    public Project saveProject(Project project) {
        return projectRepository.save(project);
    }

    public List<Project> getAllProjects() {
        return projectRepository.findAll();
    }

    public Project getProjectById(Integer id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found"));
    }

    public List<Project> getProjectsBySkill(Integer skillId) {
        return projectRepository.findBySkill_SkillIdIn(List.of(skillId));
    }

    public List<Project> getRecommendedProjects(Integer userId, Integer careerId) {
        var gaps = skillGapService.calculateSkillGaps(userId, careerId).stream()
                .filter(gap -> gap.gap() > 0)
                .toList();
        if (gaps.isEmpty()) return List.of();

        // Fetch once, then keep the original skill order even if SQL returns a different order.
        var skillIds = gaps.stream().map(SkillGapResponse::skillId).toList();
        var projectsBySkill = projectRepository.findBySkill_SkillIdIn(skillIds).stream()
                .collect(Collectors.groupingBy(project -> project.getSkill().getSkillId()));

        List<Project> recommendations = new ArrayList<>();
        for (var gap : gaps) {
            String difficulty = gap.currentLevel() < 60 ? "Beginner" : "Intermediate";
            for (Project project : projectsBySkill.getOrDefault(gap.skillId(), List.of())) {
                if (difficulty.equalsIgnoreCase(project.getDifficulty())) {
                    recommendations.add(project);
                }
            }
        }
        return recommendations;
    }
}
