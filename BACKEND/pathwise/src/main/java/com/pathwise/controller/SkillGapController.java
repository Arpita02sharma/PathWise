package com.pathwise.controller;

import com.pathwise.dto.CareerReadinessResponse;
import com.pathwise.dto.SkillGapResponse;
import com.pathwise.service.JwtService;
import com.pathwise.service.SkillGapService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/skill-gaps")
public class SkillGapController {

    private final SkillGapService skillGapService;

    public SkillGapController(SkillGapService skillGapService) {
        this.skillGapService = skillGapService;
    }

    @GetMapping
    public List<SkillGapResponse> getSkillGaps(
            @RequestParam Integer userId,
            @RequestParam Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {
        JwtService.requireOwner(jwt, userId);
        return skillGapService.calculateSkillGaps(userId, careerId);
    }

    @GetMapping("/readiness")
    public CareerReadinessResponse getCareerReadiness(
            @RequestParam Integer userId,
            @RequestParam Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {
        JwtService.requireOwner(jwt, userId);
        return skillGapService.calculateCareerReadiness(userId, careerId);
    }

    @GetMapping("/full")
    public List<SkillGapResponse> getFullSkillAnalysis(
            @RequestParam Integer userId,
            @RequestParam Integer careerId,
            @AuthenticationPrincipal Jwt jwt) {
        JwtService.requireOwner(jwt, userId);
        return skillGapService.calculateFullSkillAnalysis(userId, careerId);
    }
}
