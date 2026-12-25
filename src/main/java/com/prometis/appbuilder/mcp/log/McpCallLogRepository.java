package com.prometis.appbuilder.mcp.log;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface McpCallLogRepository extends JpaRepository<McpCallLog, Long> {
    // 보관 기간 정리(LogCleanupService)
    @Modifying
    @Query("delete from McpCallLog l where l.calledDate < :before")
    int deleteByDateBefore(@Param("before") LocalDate before);

    List<McpCallLog> findByApplicationIdOrderByIdDesc(String applicationId, Pageable pageable);
}
