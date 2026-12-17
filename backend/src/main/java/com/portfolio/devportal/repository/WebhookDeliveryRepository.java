package com.portfolio.devportal.repository;

import com.portfolio.devportal.domain.WebhookDeliveryEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDeliveryEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM WebhookDeliveryEntity d WHERE (d.status = 'PENDING' OR d.status = 'IN_PROGRESS') AND d.nextAttemptAt <= :now ORDER BY d.nextAttemptAt ASC, d.id ASC")
    List<WebhookDeliveryEntity> findDueForUpdate(@Param("now") Instant now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM WebhookDeliveryEntity d WHERE d.status = 'DEAD_LETTER' ORDER BY d.createdAt ASC, d.id ASC")
    List<WebhookDeliveryEntity> findDeadLettersForUpdate();

    boolean existsByAppIdAndEventTypeAndCreatedAtGreaterThanEqual(Long appId, String eventType, Instant since);

    List<WebhookDeliveryEntity> findTop50ByAppIdOrderByCreatedAtDescIdDesc(Long appId);
}
