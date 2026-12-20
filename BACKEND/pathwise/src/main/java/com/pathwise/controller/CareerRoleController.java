package com.pathwise.controller;

import com.pathwise.dto.CareerResponse;
import com.pathwise.entity.CareerRole;
import com.pathwise.service.CareerRoleService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/careers")
public class CareerRoleController {

    private final CareerRoleService careerRoleService;

    public CareerRoleController(CareerRoleService careerRoleService) {
        this.careerRoleService = careerRoleService;
    }

    @PostMapping
    public CareerResponse createCareerRole(@RequestBody CareerRole careerRole) {
        return CareerResponse.from(careerRoleService.saveCareerRole(careerRole));
    }

    @GetMapping
    public List<CareerResponse> getAllCareerRoles() {
        return careerRoleService.getAllCareerRoles().stream().map(CareerResponse::from).toList();
    }

    @GetMapping("/{id}")
    public Optional<CareerResponse> getCareerRoleById(@PathVariable Integer id) {
        return careerRoleService.getCareerRoleById(id).map(CareerResponse::from);
    }

    @DeleteMapping("/{id}")
    public void deleteCareerRole(@PathVariable Integer id) {
        careerRoleService.deleteCareerRole(id);
    }
}
