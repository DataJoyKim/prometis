package com.prometis.appbuilder.app.workflow.log;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface WorkflowNodeExecutionLogRepository extends JpaRepository<WorkflowNodeExecutionLog, Long> {

    List<WorkflowNodeExecutionLog> findByApplicationIdAndExecutionIdOrderBySeq(String applicationId, String executionId);

    @Modifying
    @Query("delete from WorkflowNodeExecutionLog l where l.executedDate < :before")
    int deleteByDateBefore(@Param("before") LocalDate before);
}
