package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.time.LocalDate;
import java.util.List;

public interface ExecutionOccurrenceRepository extends JpaRepository<ExecutionOccurrence, Long> {

    List<ExecutionOccurrence> findByDueDateBetweenOrderByDueDateAsc(LocalDate from, LocalDate to);

    List<ExecutionOccurrence> findByScheduleAndDueDateGreaterThanEqualAndStatus(
            ExecutionSchedule schedule, LocalDate fromDate, OccurrenceStatus status);

    List<ExecutionOccurrence> findByScheduleOrderByDueDateDesc(ExecutionSchedule schedule);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ExecutionOccurrence> findByDueDateBeforeAndStatus(LocalDate date, OccurrenceStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ExecutionOccurrence> findByDueDateAndStatus(LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByAssignedToAndProjectAndStatusInOrderByDueDateAsc(
            User assignedTo, Project project, List<OccurrenceStatus> statuses);

    boolean existsByScheduleAndDueDate(ExecutionSchedule schedule, LocalDate dueDate);
}
