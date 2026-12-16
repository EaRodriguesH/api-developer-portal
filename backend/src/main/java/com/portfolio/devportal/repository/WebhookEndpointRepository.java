package com.portfolio.devportal.repository;

import com.portfolio.devportal.domain.WebhookEndpointEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpointEntity, Long> {
    List<WebhookEndpointEntity> findByAppIdAndActiveTrue(Long appId);
    List<WebhookEndpointEntity> findByAppIdOrderByCreatedAtDesc(Long appId);
    Optional<WebhookEndpointEntity> findByEndpointId(String endpointId);
}
