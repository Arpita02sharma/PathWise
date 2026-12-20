
package com.pathwise.controller;

import com.pathwise.dto.LoginRequest;
import com.pathwise.dto.LoginResponse;
import com.pathwise.dto.RegisterRequest;
import com.pathwise.dto.UserResponse;
import com.pathwise.entity.User;
import com.pathwise.service.UserService;
import com.pathwise.service.JwtService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@CrossOrigin(origins = {
        "http://127.0.0.1:5500",
        "http://localhost:5500"
})
public class UserController {

    private final UserService userService;
    private final JwtService jwtService;

    public UserController(
            UserService userService,
            JwtService jwtService) {

        this.userService = userService;
        this.jwtService = jwtService;
    }

    @PostMapping
    public ResponseEntity<UserResponse> createUser(
            @Valid @RequestBody RegisterRequest request) {

        User user = new User();

        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setPassword(request.getPassword());
        user.setEducation(request.getEducation());
        user.setSemester(request.getSemester());
        user.setLearningHours(request.getLearningHours());

        User savedUser = userService.saveUser(user, request.getCareerId());

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(convertToResponse(savedUser));
    }

    @GetMapping
    public ResponseEntity<List<UserResponse>> getAllUsers() {

        List<UserResponse> users = userService.getAllUsers()
                .stream()
                .map(this::convertToResponse)
                .toList();

        return ResponseEntity.ok(users);
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserResponse> getUserById(
            @PathVariable Integer id,
            @AuthenticationPrincipal Jwt jwt) {

        // Verify that the user owns this profile

        if (!JwtService.isOwner(jwt, id)) {

            return ResponseEntity
                    .status(HttpStatus.FORBIDDEN)
                    .build();
        }

        return userService.getUserById(id)
                .map(user -> ResponseEntity.ok(
                        convertToResponse(user)
                ))
                .orElseGet(() ->
                        ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(
            @PathVariable Integer id) {

        if (userService.getUserById(id).isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        userService.deleteUser(id);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request) {

        User user = userService.login(
                request.getEmail(),
                request.getPassword()
        );

        if (user == null) {

            LoginResponse response = new LoginResponse(
                    null,
                    null,
                    null,
                    "Invalid email or password"
            );

            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(response);
        }

        // Generate JWT token

        String token = jwtService.generateToken(user);

        LoginResponse response = new LoginResponse(
                user.getUserId(),
                user.getName(),
                user.getEmail(),
                "Login successful",
                token,
                "Bearer",
                jwtService.getExpirationTime()
        );

        return ResponseEntity.ok(response);
    }

    private UserResponse convertToResponse(User user) {

        Integer careerId = null;
        String careerName = null;

        if (user.getCareer() != null) {
            careerId = user.getCareer().getCareerId();
            careerName = user.getCareer().getCareerName();
        }

        return new UserResponse(
                user.getUserId(),
                user.getName(),
                user.getEmail(),
                careerId,
                careerName
        );
    }
}
