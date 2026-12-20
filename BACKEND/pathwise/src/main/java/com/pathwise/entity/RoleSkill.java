package com.pathwise.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "role_skills")
@IdClass(RoleSkillId.class)
public class RoleSkill {

    @Id
    @Column(name = "career_id")
    private Integer careerId;

    @Id
    @Column(name = "skill_id")
    private Integer skillId;

    @Column(name = "required_level")
    private Integer requiredLevel;

    public RoleSkill() {
    }

    public Integer getCareerId() {
        return careerId;
    }

    public void setCareerId(Integer careerId) {
        this.careerId = careerId;
    }

    public Integer getSkillId() {
        return skillId;
    }

    public void setSkillId(Integer skillId) {
        this.skillId = skillId;
    }

    public Integer getRequiredLevel() {
        return requiredLevel;
    }

    public void setRequiredLevel(Integer requiredLevel) {
        this.requiredLevel = requiredLevel;
    }
}