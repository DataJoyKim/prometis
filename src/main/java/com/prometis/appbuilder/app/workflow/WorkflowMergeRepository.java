package com.prometis.appbuilder.app.workflow;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkflowMergeRepository extends JpaRepository<WorkflowMerge, Long> {
    List<WorkflowMerge> findByWorkflowId(Long workflowId);

    void deleteByWorkflowId(Long workflowId);
}
