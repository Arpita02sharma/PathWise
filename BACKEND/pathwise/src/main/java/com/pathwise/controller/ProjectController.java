package com.pathwise.controller;

import com.pathwise.dto.ProjectResponse;
import com.pathwise.entity.Project;
import com.pathwise.service.JwtService;
import com.pathwise.service.ProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    public ProjectResponse createProject(@RequestBody Project project) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Project creation is restricted.");
    }

    @GetMapping
    public List<ProjectResponse> getAllProjects() {
        return projectService.getAllProjects().stream().map(ProjectResponse::from).toList();
    }

    @GetMapping("/{id}")
    public ProjectResponse getProjectById(@PathVariable Integer id) {
        return ProjectResponse.from(projectService.getProjectById(id));
    }

    @GetMapping("/skill/{skillId}")
    public List<ProjectResponse> getProjectsBySkill(@PathVariable Integer skillId) {
        return projectService.getProjectsBySkill(skillId).stream().map(ProjectResponse::from).toList();
    }

    @GetMapping("/recommend")
    public List<ProjectResponse> getRecommendedProjects(
            @RequestParam Integer userId,
            @RequestParam Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {
        JwtService.requireOwner(jwt, userId);
        return projectService.getRecommendedProjects(userId, careerId)
                .stream().map(ProjectResponse::from).toList();
    }
}
