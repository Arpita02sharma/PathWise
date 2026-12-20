package com.pathwise.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public class AssessmentSubmission {

    @NotNull @Positive
    private Integer userId;

    @NotNull @Positive
    private Integer skillId;

    @NotNull
    @Size(min = 1, max = 10, message = "Submit answers for 1 to 10 questions")
    private List<@NotNull @Pattern(regexp = "[A-Da-d]", message = "Choose A, B, C or D") String> answers;

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public Integer getSkillId() {
        return skillId;
    }

    public void setSkillId(Integer skillId) {
        this.skillId = skillId;
    }

    public List<String> getAnswers() {
        return answers;
    }

    public void setAnswers(List<String> answers) {
        this.answers = answers;
    }
}
