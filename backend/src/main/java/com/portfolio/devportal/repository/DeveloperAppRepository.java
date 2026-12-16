package com.portfolio.devportal.repository;

import com.portfolio.devportal.domain.DeveloperAppEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DeveloperAppRepository extends JpaRepository<DeveloperAppEntity, Long> {
    Optional<DeveloperAppEntity> findByAppCodeIgnoreCase(String appCode);
}
