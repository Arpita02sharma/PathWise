
package com.pathwise.controller;

import com.pathwise.dto.RoadmapResponse;
import com.pathwise.entity.Roadmap;
import com.pathwise.service.JwtService;
import com.pathwise.service.RoadmapService;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/roadmaps")
public class RoadmapController {

    private final RoadmapService roadmapService;

    public RoadmapController(RoadmapService roadmapService) {
        this.roadmapService = roadmapService;
    }

    // CREATE ROADMAP ITEM

    @PostMapping
    public RoadmapResponse createRoadmapItem(
            @RequestParam Integer userId,
            @RequestParam Integer skillId,
            @RequestParam Integer currentLevel,
            @RequestParam Integer targetLevel,
            @RequestParam String learningResource,
            @AuthenticationPrincipal Jwt jwt) {

        JwtService.requireOwner(jwt, userId);

        return convertToResponse(
                roadmapService.createRoadmapItem(
                        userId,
                        skillId,
                        currentLevel,
                        targetLevel,
                        learningResource
                )
        );
    }

    // GET USER-SPECIFIC ROADMAPS

    @GetMapping
    public List<RoadmapResponse> getAllRoadmaps(
            @RequestParam(required = false) Integer userId,
            @RequestParam(required = false) Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {

        if (jwt == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED
            );
        }

        if (userId == null && careerId == null) {

            return roadmapService.getRoadmapsByUserAndCareer(Integer.valueOf(jwt.getSubject()), null);
        }

        if (userId == null || careerId == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Both userId and careerId are required"
            );
        }

        JwtService.requireOwner(jwt, userId);

        return roadmapService.getRoadmapsByUserAndCareer(userId, careerId);
    }

    // GET ROADMAP BY ID

    @GetMapping("/{id}")
    public RoadmapResponse getRoadmapById(
            @PathVariable Integer id,
            @AuthenticationPrincipal Jwt jwt) {

        Roadmap roadmap = validateRoadmapOwnership(id, jwt);

        return convertToResponse(roadmap);
    }

    // GENERATE ROADMAP

    @PostMapping("/generate")
    public List<RoadmapResponse> generateRoadmap(
            @RequestParam Integer userId,
            @RequestParam Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {

        JwtService.requireOwner(jwt, userId);

        return roadmapService.generateRoadmap(userId, careerId)
                .stream()
                .map(this::convertToResponse)
                .toList();
    }

    // UPDATE ROADMAP STATUS

    @PutMapping("/{id}/status")
    public RoadmapResponse updateStatus(
            @PathVariable Integer id,
            @RequestParam String status,
            @AuthenticationPrincipal Jwt jwt) {

        Roadmap roadmap = validateRoadmapOwnership(id, jwt);
        return convertToResponse(roadmapService.updateStatus(roadmap, status));
    }

    // GET USER OR CAREER-SPECIFIC PROGRESS

    @GetMapping("/progress")
    public double getProgressPercentage(
            @RequestParam Integer userId,
            @RequestParam(required = false) Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {

        JwtService.requireOwner(jwt, userId);

        return roadmapService.getProgressPercentage(userId, careerId);
    }

    // VERIFY ROADMAP OWNERSHIP

    private Roadmap validateRoadmapOwnership(
            Integer id, Jwt jwt) {

        Roadmap roadmap = roadmapService.getRoadmapById(id);

        if (roadmap == null) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Roadmap not found"
            );
        }

        JwtService.requireOwner(jwt, roadmap.getUser() == null ? null : roadmap.getUser().getUserId());

        return roadmap;
    }

    // CONVERT ENTITY TO DTO

    private RoadmapResponse convertToResponse(Roadmap roadmap) {

        return new RoadmapResponse(
                roadmap.getRoadmapId(),
                roadmap.getCurrentLevel(),
                roadmap.getTargetLevel(),
                roadmap.getLearningResource(),
                roadmap.getStatus(),

                new RoadmapResponse.SkillInfo(
                        roadmap.getSkill().getSkillId(),
                        roadmap.getSkill().getSkillName()
                ),

                new RoadmapResponse.UserInfo(
                        roadmap.getUser().getUserId()
                )
        );
    }
}
