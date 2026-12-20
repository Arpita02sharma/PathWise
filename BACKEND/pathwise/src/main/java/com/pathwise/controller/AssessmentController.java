
package com.pathwise.controller;

import com.pathwise.dto.AssessmentSubmission;
import com.pathwise.dto.AssessmentResponse;
import com.pathwise.dto.AssessmentResultResponse;
import com.pathwise.entity.Assessment;
import com.pathwise.service.AssessmentService;
import com.pathwise.service.JwtService;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/assessments")
public class AssessmentController {

    private final AssessmentService assessmentService;

    public AssessmentController(
            AssessmentService assessmentService) {
        this.assessmentService = assessmentService;
    }

    @PostMapping
    public AssessmentResultResponse submitAssessment(
            @Valid @RequestBody AssessmentSubmission submission,
            @AuthenticationPrincipal Jwt jwt) {

        if (!JwtService.isOwner(jwt, submission.getUserId())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot submit another user's assessment."
            );
        }

        return assessmentService.submitAssessment(submission);
    }

    @GetMapping
    public List<AssessmentResponse> getAllAssessments(
            @AuthenticationPrincipal Jwt jwt) {

        if (jwt == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED
            );
        }

        return assessmentService.getUserAssessments(Integer.valueOf(jwt.getSubject()))
                .stream().map(AssessmentResponse::from).toList();
    }

    @GetMapping("/{id}")
    public AssessmentResponse getAssessmentById(
            @PathVariable Integer id,
            @AuthenticationPrincipal Jwt jwt) {

        Assessment assessment =
                assessmentService.getAssessmentById(id);

        if (assessment == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Assessment not found."
            );
        }

        JwtService.requireOwner(jwt, assessment.getUser() == null ? null : assessment.getUser().getUserId());

        return AssessmentResponse.from(assessment);
    }
}
