package com.pathwise.dto;

import java.util.List;

public record CareerReadinessResponse(
        Double readinessPercentage, int earnedPoints, int requiredPoints,
        int assessedCount, int unassessedCount, int gapCount,
        List<SkillGapResponse> skills) {}
