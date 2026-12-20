package com.pathwise.controller;

import com.pathwise.dto.SkillResponse;
import com.pathwise.service.SkillService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@RestController
@RequestMapping("/api/skills")
public class SkillController {

    private final SkillService skillService;

    public SkillController(SkillService skillService) {
        this.skillService = skillService;
    }

    @GetMapping
    public List<SkillResponse> getAllSkills() {
        return skillService.getAllSkills().stream().map(SkillResponse::from).toList();
    }

    @GetMapping("/{id}")
    public SkillResponse getSkillById(@PathVariable Integer id) {
        return SkillResponse.from(skillService.getSkillById(id));
    }
}
