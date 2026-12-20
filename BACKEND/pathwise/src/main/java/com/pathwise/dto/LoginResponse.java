package com.pathwise.dto;

public class LoginResponse {

    private Integer userId;
    private String name;
    private String email;
    private String message;

    private String token;
    private String tokenType;
    private Long expiresIn;

    public LoginResponse(
            Integer userId,
            String name,
            String email,
            String message) {

        this(userId, name, email, message,
                null, null, null);
    }

    public LoginResponse(
            Integer userId,
            String name,
            String email,
            String message,
            String token,
            String tokenType,
            Long expiresIn) {

        this.userId = userId;
        this.name = name;
        this.email = email;
        this.message = message;
        this.token = token;
        this.tokenType = tokenType;
        this.expiresIn = expiresIn;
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

    public String getMessage() {
        return message;
    }

    public String getToken() {
        return token;
    }

    public String getTokenType() {
        return tokenType;
    }

    public Long getExpiresIn() {
        return expiresIn;
    }
}