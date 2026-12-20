package com.pathwise.controller;

import com.pathwise.dto.RoleSkillResponse;
import com.pathwise.service.RoleSkillService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/role-skills")
public class RoleSkillController {

    private final RoleSkillService roleSkillService;

    public RoleSkillController(RoleSkillService roleSkillService) {
        this.roleSkillService = roleSkillService;
    }

    @GetMapping
    public List<RoleSkillResponse> getAllRoleSkills() {
        return roleSkillService.getAllRoleSkills().stream().map(RoleSkillResponse::from).toList();
    }
}
