package com.pathwise.service;

import com.pathwise.entity.CareerRole;
import com.pathwise.repository.CareerRoleRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class CareerRoleService {

    private final CareerRoleRepository careerRoleRepository;

    public CareerRoleService(CareerRoleRepository careerRoleRepository) {
        this.careerRoleRepository = careerRoleRepository;
    }

    public CareerRole saveCareerRole(CareerRole careerRole) {
        return careerRoleRepository.save(careerRole);
    }

    public List<CareerRole> getAllCareerRoles() {
        return careerRoleRepository.findAll();
    }

    public Optional<CareerRole> getCareerRoleById(Integer id) {
        return careerRoleRepository.findById(id);
    }

    public void deleteCareerRole(Integer id) {
        careerRoleRepository.deleteById(id);
    }
}