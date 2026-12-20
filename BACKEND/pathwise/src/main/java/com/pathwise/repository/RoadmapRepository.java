package com.pathwise.repository;

import com.pathwise.entity.Roadmap;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RoadmapRepository extends JpaRepository<Roadmap, Integer> {

    Optional<Roadmap> findByUser_UserIdAndSkill_SkillId(Integer userId, Integer skillId);

    @EntityGraph(attributePaths = "skill")
    List<Roadmap> findByUser_UserIdAndSkill_SkillIdIn(Integer userId, List<Integer> skillIds);
}
