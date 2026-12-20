package com.teamtime.repository;

import com.teamtime.entity.TaskAssignmentHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TaskAssignmentHistoryRepository extends JpaRepository<TaskAssignmentHistory, Long> {
    List<TaskAssignmentHistory> findByTaskIdOrderByCreatedAtDesc(Long taskId);
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("DELETE FROM TaskAssignmentHistory t WHERE t.task.id = :taskId")
    void deleteByTaskId(@org.springframework.data.repository.query.Param("taskId") Long taskId);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE TaskAssignmentHistory t SET t.assignedBy = null WHERE t.assignedBy.id = :userId")
    void clearAssignedBy(@org.springframework.data.repository.query.Param("userId") Long userId);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE TaskAssignmentHistory t SET t.assignedTo = null WHERE t.assignedTo.id = :userId")
    void clearAssignedTo(@org.springframework.data.repository.query.Param("userId") Long userId);
}
