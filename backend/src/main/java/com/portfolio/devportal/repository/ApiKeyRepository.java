package com.portfolio.devportal.repository;

import com.portfolio.devportal.domain.ApiKeyEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ApiKeyRepository extends JpaRepository<ApiKeyEntity, Long> {
    Optional<ApiKeyEntity> findByKeyHash(String keyHash);
    Optional<ApiKeyEntity> findByKeyId(String keyId);
    List<ApiKeyEntity> findByAppIdOrderByCreatedAtDescIdDesc(Long appId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT k FROM ApiKeyEntity k WHERE k.keyId = :keyId")
    Optional<ApiKeyEntity> findByKeyIdForUpdate(@Param("keyId") String keyId);
}
