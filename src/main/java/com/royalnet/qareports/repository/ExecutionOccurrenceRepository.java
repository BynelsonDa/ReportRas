package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ExecutionOccurrenceRepository extends JpaRepository<ExecutionOccurrence, Long> {

    List<ExecutionOccurrence> findByDueDateBetweenOrderByDueDateAsc(LocalDate from, LocalDate to);

    List<ExecutionOccurrence> findByScheduleAndDueDateGreaterThanEqualAndStatus(
            ExecutionSchedule schedule, LocalDate fromDate, OccurrenceStatus status);

    List<ExecutionOccurrence> findByScheduleOrderByDueDateDesc(ExecutionSchedule schedule);

    List<ExecutionOccurrence> findByDueDateBeforeAndStatus(LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByDueDateAndStatus(LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByAssignedToAndProjectAndStatusInOrderByDueDateAsc(
            User assignedTo, Project project, List<OccurrenceStatus> statuses);

    boolean existsByScheduleAndDueDate(ExecutionSchedule schedule, LocalDate dueDate);
}
