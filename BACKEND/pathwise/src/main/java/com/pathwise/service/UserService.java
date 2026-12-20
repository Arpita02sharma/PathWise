package com.pathwise.service;

import com.pathwise.entity.User;
import com.pathwise.exception.DuplicateEmailException;
import com.pathwise.repository.CareerRoleRepository;
import com.pathwise.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CareerRoleRepository careerRoleRepository;

    public UserService(
            UserRepository userRepository,
            CareerRoleRepository careerRoleRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.careerRoleRepository = careerRoleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public User saveUser(User user, Integer careerId) {

        validatePasswordLength(user.getPassword());
        user.setCareer(careerRoleRepository.findById(careerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Choose a valid career")));

        if (userRepository.existsByEmail(user.getEmail())) {
            throw new DuplicateEmailException("Email already exists");
        }

        String encodedPassword =
                passwordEncoder.encode(user.getPassword());

        user.setPassword(encodedPassword);

        return userRepository.save(user);
    }

    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    public Optional<User> getUserById(Integer id) {
        return userRepository.findById(id);
    }

    public Integer requireCareerId(Integer userId, Integer requestedCareerId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getCareer() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No career assigned");
        }
        Integer savedCareerId = user.getCareer().getCareerId();
        if (requestedCareerId != null && !requestedCareerId.equals(savedCareerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Career does not match your profile");
        }
        return savedCareerId;
    }

    public void deleteUser(Integer id) {
        userRepository.deleteById(id);
    }

    public User login(String email, String password) {
        validatePasswordLength(password);
        return userRepository.findByEmail(email)
                .filter(user -> passwordEncoder.matches(password, user.getPassword()))
                .orElse(null);
    }

    private void validatePasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Password exceeds the 72-byte limit");
        }
    }
}
