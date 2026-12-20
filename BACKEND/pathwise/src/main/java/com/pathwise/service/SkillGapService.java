package com.pathwise.service;

import com.pathwise.dto.CareerReadinessResponse;
import com.pathwise.dto.SkillGapResponse;
import com.pathwise.entity.RoleSkill;
import com.pathwise.entity.Skill;
import com.pathwise.repository.AssessmentRepository;
import com.pathwise.repository.RoleSkillRepository;
import com.pathwise.repository.SkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
@Transactional(readOnly = true)
public class SkillGapService {

    private final AssessmentRepository assessmentRepository;
    private final RoleSkillRepository roleSkillRepository;
    private final SkillRepository skillRepository;
    private final UserService userService;

    public SkillGapService(AssessmentRepository assessmentRepository,
                           RoleSkillRepository roleSkillRepository,
                           SkillRepository skillRepository,
                           UserService userService) {
        this.assessmentRepository = assessmentRepository;
        this.roleSkillRepository = roleSkillRepository;
        this.skillRepository = skillRepository;
        this.userService = userService;
    }

    // Roadmaps and projects use only assessed skills from the saved career.
    public List<SkillGapResponse> calculateSkillGaps(Integer userId, Integer careerId) {
        return analyzeSkills(userId, careerId, false).stream()
                .filter(item -> item.requiredLevel() != null)
                .toList();
    }

    public CareerReadinessResponse calculateCareerReadiness(Integer userId, Integer careerId) {
        List<SkillGapResponse> skills = calculateFullSkillAnalysis(userId, careerId).stream()
                .filter(item -> item.requiredLevel() != null)
                .sorted(Comparator.comparingInt(SkillGapResponse::gap).reversed()
                        .thenComparingInt(SkillGapResponse::skillId))
                .toList();

        int earned = 0;
        int required = 0;
        int assessed = 0;
        int gaps = 0;
        for (var skill : skills) {
            earned += Math.min(skill.currentLevel(), skill.requiredLevel());
            required += skill.requiredLevel();
            if (skill.assessed()) assessed++;
            if (skill.gap() > 0) gaps++;
        }

        Double percentage = required == 0 ? null : Math.round(1000.0 * earned / required) / 10.0;
        return new CareerReadinessResponse(percentage, earned, required, assessed,
                skills.size() - assessed, gaps, skills);
    }

    public List<SkillGapResponse> calculateFullSkillAnalysis(Integer userId, Integer careerId) {
        return analyzeSkills(userId, careerId, true);
    }

    private List<SkillGapResponse> analyzeSkills(Integer userId, Integer careerId, boolean includeUnassessed) {
        Integer savedCareerId = userService.requireCareerId(userId, careerId);
        Map<Integer, Integer> remainingTargets = new TreeMap<>();
        for (RoleSkill target : roleSkillRepository.findByCareerId(savedCareerId)) {
            remainingTargets.put(target.getSkillId(), target.getRequiredLevel());
        }

        List<SkillGapResponse> analysis = new ArrayList<>();
        for (var score : assessmentRepository.findLatestScores(userId)) {
            Integer target = remainingTargets.remove(score.skillId());
            analysis.add(SkillGapResponse.from(score.skillId(), score.skillName(), true,
                    score.currentLevel(), target));
        }

        if (includeUnassessed && !remainingTargets.isEmpty()) {
            for (Skill skill : skillRepository.findAllById(List.copyOf(remainingTargets.keySet()))) {
                analysis.add(SkillGapResponse.from(skill.getSkillId(), skill.getSkillName(), false,
                        0, remainingTargets.get(skill.getSkillId())));
            }
        }
        return analysis;
    }
}
