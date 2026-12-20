package com.pathwise.service;

import com.pathwise.entity.RoleSkill;
import com.pathwise.repository.RoleSkillRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RoleSkillService {

    private final RoleSkillRepository roleSkillRepository;

    public RoleSkillService(RoleSkillRepository roleSkillRepository) {
        this.roleSkillRepository = roleSkillRepository;
    }

    public List<RoleSkill> getAllRoleSkills() {
        return roleSkillRepository.findAll();
    }
}