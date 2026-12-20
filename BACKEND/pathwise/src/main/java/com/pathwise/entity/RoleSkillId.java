package com.pathwise.entity;

import java.io.Serializable;
import java.util.Objects;

public class RoleSkillId implements Serializable {

    private Integer careerId;
    private Integer skillId;

    public RoleSkillId() {
    }

    public RoleSkillId(Integer careerId, Integer skillId) {
        this.careerId = careerId;
        this.skillId = skillId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RoleSkillId)) return false;

        RoleSkillId that = (RoleSkillId) o;

        return Objects.equals(careerId, that.careerId)
                && Objects.equals(skillId, that.skillId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(careerId, skillId);
    }
}