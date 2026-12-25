package com.prometis.appbuilder.mcp.token;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface McpTokenRepository extends JpaRepository<McpToken, Long> {
    Optional<McpToken> findByTokenHash(String tokenHash);

    List<McpToken> findByApplicationIdOrderByCreatedAtDesc(String applicationId);

    Optional<McpToken> findByIdAndApplicationId(Long id, String applicationId);

    // 마지막 사용 시각. 요청마다 쓰지 않도록 이미 최근에 남겼으면 건너뛴다
    @Modifying
    @Query("update McpToken t set t.lastUsedAt = :now where t.id = :id and (t.lastUsedAt is null or t.lastUsedAt < :before)")
    int recordUse(@Param("id") Long id, @Param("now") LocalDateTime now, @Param("before") LocalDateTime before);
}
