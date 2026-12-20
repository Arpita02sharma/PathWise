


package com.pathwise.dto;

public class UserResponse {

    private Integer userId;
    private String name;
    private String email;
    private Integer careerId;
    private String careerName;

    public UserResponse(
            Integer userId,
            String name,
            String email,
            Integer careerId,
            String careerName) {

        this.userId = userId;
        this.name = name;
        this.email = email;
        this.careerId = careerId;
        this.careerName = careerName;
    }

    public Integer getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public Integer getCareerId() {
        return careerId;
    }

    public String getCareerName() {
        return careerName;
    }
}
