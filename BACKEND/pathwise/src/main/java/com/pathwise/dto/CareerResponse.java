package com.pathwise.dto;

import com.pathwise.entity.CareerRole;

public record CareerResponse(Integer careerId, String careerName) {
    public static CareerResponse from(CareerRole career) {
        return new CareerResponse(career.getCareerId(), career.getCareerName());
    }
}
