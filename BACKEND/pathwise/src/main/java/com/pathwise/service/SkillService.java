package com.pathwise.service;

import com.pathwise.entity.Skill;
import com.pathwise.repository.SkillRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SkillService {

    private final SkillRepository skillRepository;

    public SkillService(SkillRepository skillRepository) {
        this.skillRepository = skillRepository;
    }

    public List<Skill> getAllSkills() {
        return skillRepository.findAll();
    }
    public Skill getSkillById(Integer id) {
        return skillRepository.findById(id).orElse(null);
    }
}