package com.portfolio.devportal.repository;

import com.portfolio.devportal.domain.UsageEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UsageEventRepository extends JpaRepository<UsageEventEntity, Long> {
    long countByAppIdAndBillingMonthAndStatusCodeLessThan(Long appId, String billingMonth, int statusCode);
    List<UsageEventEntity> findTop50ByAppIdOrderByCreatedAtDescIdDesc(Long appId);
}
