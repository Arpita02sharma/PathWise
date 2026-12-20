package com.pathwise.repository;

import com.pathwise.entity.RoleSkill;
import com.pathwise.entity.RoleSkillId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoleSkillRepository
        extends JpaRepository<RoleSkill, RoleSkillId> {

    List<RoleSkill> findByCareerId(Integer careerId);

}