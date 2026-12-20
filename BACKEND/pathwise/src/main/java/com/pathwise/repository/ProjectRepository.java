package com.pathwise.repository;

import com.pathwise.entity.Project;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProjectRepository extends JpaRepository<Project, Integer> {

    @Override
    @EntityGraph(attributePaths = "skill")
    List<Project> findAll();

    @EntityGraph(attributePaths = "skill")
    List<Project> findBySkill_SkillIdIn(List<Integer> skillIds);
}
