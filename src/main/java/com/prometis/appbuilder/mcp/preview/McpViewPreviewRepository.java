package com.prometis.appbuilder.mcp.preview;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface McpViewPreviewRepository extends JpaRepository<McpViewPreview, Long> {
    Optional<McpViewPreview> findByTokenHash(String tokenHash);

    long countByApplicationId(String applicationId);

    /**
     * 아직 열지 않았고 유효한 미리보기만 연 것으로 표시한다. 서버 여러 대가 같은 토큰을 동시에 열어도 하나만 1 을 받는다.
     * 이미 읽어 둔 엔티티가 옛 openedAt 을 들고 있지 않도록 영속성 컨텍스트를 비운다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update McpViewPreview p set p.openedAt = :now where p.tokenHash = :tokenHash and p.openedAt is null and p.expiresAt > :now")
    int markOpened(@Param("tokenHash") String tokenHash, @Param("now") LocalDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from McpViewPreview p where p.expiresAt <= :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}
