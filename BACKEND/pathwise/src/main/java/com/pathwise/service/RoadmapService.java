package com.pathwise.service;

import com.pathwise.dto.RoadmapResponse;
import com.pathwise.dto.SkillGapResponse;
import com.pathwise.entity.Roadmap;
import com.pathwise.entity.Skill;
import com.pathwise.entity.User;
import com.pathwise.repository.RoadmapRepository;
import com.pathwise.repository.SkillRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class RoadmapService {

    private final RoadmapRepository roadmapRepository;
    private final SkillGapService skillGapService;
    private final SkillRepository skillRepository;

    public RoadmapService(RoadmapRepository roadmapRepository,
                          SkillGapService skillGapService,
                          SkillRepository skillRepository) {
        this.roadmapRepository = roadmapRepository;
        this.skillGapService = skillGapService;
        this.skillRepository = skillRepository;
    }

    public Roadmap createRoadmapItem(Integer userId, Integer skillId, Integer currentLevel,
                                     Integer targetLevel, String learningResource) {
        return roadmapRepository.findByUser_UserIdAndSkill_SkillId(userId, skillId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Roadmap items are generated from assessments."));
    }

    public Roadmap getRoadmapById(Integer id) {
        return roadmapRepository.findById(id).orElse(null);
    }

    private Map<Integer, Roadmap> savedBySkill(Integer userId, List<SkillGapResponse> gaps) {
        if (gaps.isEmpty()) return Map.of();

        List<Integer> ids = gaps.stream().map(SkillGapResponse::skillId).toList();
        Map<Integer, Roadmap> saved = new HashMap<>();
        for (Roadmap item : roadmapRepository.findByUser_UserIdAndSkill_SkillIdIn(userId, ids)) {
            saved.put(item.getSkill().getSkillId(), item);
        }
        return saved;
    }

    // A GET can show the latest score without updating the stored roadmap.
    public List<RoadmapResponse> getRoadmapsByUserAndCareer(Integer userId, Integer careerId) {
        var gaps = skillGapService.calculateSkillGaps(userId, careerId);
        var saved = savedBySkill(userId, gaps);
        return gaps.stream().map(gap -> preview(userId, saved.get(gap.skillId()), gap)).toList();
    }

    private RoadmapResponse preview(Integer userId, Roadmap saved, SkillGapResponse gap) {
        int current = gap.currentLevel();
        int target = gap.requiredLevel();
        boolean complete = current >= target;
        String resource = complete ? "Skill level achieved: " + current + "%."
                : "Improve " + gap.skillName() + " from " + current + "% to " + target + "%.";
        return new RoadmapResponse(saved == null ? null : saved.getRoadmapId(), current, target,
                resource, complete ? "COMPLETED" : "IN_PROGRESS",
                new RoadmapResponse.SkillInfo(gap.skillId(), gap.skillName()),
                new RoadmapResponse.UserInfo(userId));
    }

    // Only explicit generation persists roadmap data.
    @Transactional
    public List<Roadmap> generateRoadmap(Integer userId, Integer careerId) {
        var gaps = skillGapService.calculateSkillGaps(userId, careerId);
        if (gaps.isEmpty()) return List.of();

        var saved = savedBySkill(userId, gaps);
        var missingIds = gaps.stream().map(SkillGapResponse::skillId)
                .filter(id -> !saved.containsKey(id)).toList();
        Map<Integer, Skill> newSkills = new HashMap<>();
        if (!missingIds.isEmpty()) {
            for (Skill skill : skillRepository.findAllById(missingIds)) {
                newSkills.put(skill.getSkillId(), skill);
            }
        }

        User user = new User();
        user.setUserId(userId);
        List<Roadmap> roadmaps = new ArrayList<>();
        for (var gap : gaps) {
            Roadmap roadmap = saved.get(gap.skillId());
            if (roadmap == null) {
                Skill skill = newSkills.get(gap.skillId());
                if (skill == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Skill not found");
                }
                roadmap = new Roadmap();
                roadmap.setUser(user);
                roadmap.setSkill(skill);
            }
            RoadmapResponse item = preview(userId, roadmap, gap);
            roadmap.setCurrentLevel(item.currentLevel());
            roadmap.setTargetLevel(item.targetLevel());
            roadmap.setStatus(item.status());
            roadmap.setLearningResource(item.learningResource());
            roadmaps.add(roadmap);
        }
        return roadmapRepository.saveAll(roadmaps);
    }

    public Roadmap updateStatus(Roadmap roadmap, String status) {
        if (!status.equalsIgnoreCase(roadmap.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Roadmap status is updated automatically based on assessment results.");
        }
        return roadmap;
    }

    public double getProgressPercentage(Integer userId, Integer careerId) {
        var gaps = skillGapService.calculateSkillGaps(userId, careerId);
        if (gaps.isEmpty()) return 0.0;
        long completed = gaps.stream().filter(gap -> gap.gap() == 0).count();
        return (completed * 100.0) / gaps.size();
    }
}
