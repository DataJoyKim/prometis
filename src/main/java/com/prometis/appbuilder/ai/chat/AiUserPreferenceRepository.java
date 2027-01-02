package com.prometis.appbuilder.ai.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface AiUserPreferenceRepository extends JpaRepository<AiUserPreference, Long> {
    Optional<AiUserPreference> findByApplicationIdAndUserId(String applicationId, Long userId);

    @Transactional
    @Modifying
    @Query("update AiUserPreference p set p.temporary = :temporary where p.applicationId = :applicationId and p.userId = :userId")
    int change(@Param("applicationId") String applicationId, @Param("userId") Long userId, @Param("temporary") boolean temporary);
}
