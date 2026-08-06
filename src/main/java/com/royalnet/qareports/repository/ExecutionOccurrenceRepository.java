package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ExecutionOccurrenceRepository extends JpaRepository<ExecutionOccurrence, Long> {

    List<ExecutionOccurrence> findByDueDateBetweenOrderByDueDateAsc(LocalDate from, LocalDate to);

    List<ExecutionOccurrence> findByDueDateBetweenAndAssignedToOrderByDueDateAsc(
            LocalDate from, LocalDate to, User assignedTo);

    List<ExecutionOccurrence> findByScheduleAndDueDateGreaterThanEqualAndStatus(
            ExecutionSchedule schedule, LocalDate fromDate, OccurrenceStatus status);

    Optional<ExecutionOccurrence> findFirstByScheduleAndDueDateGreaterThanEqualAndStatusOrderByDueDateAsc(
            ExecutionSchedule schedule, LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByScheduleOrderByDueDateDesc(ExecutionSchedule schedule);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ExecutionOccurrence> findByDueDateBeforeAndStatus(LocalDate date, OccurrenceStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ExecutionOccurrence> findByDueDateAndStatus(LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByAssignedToAndProjectAndStatusInOrderByDueDateAsc(
            User assignedTo, Project project, List<OccurrenceStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ExecutionOccurrence> findFirstByAssignedToAndProjectAndStatusInOrderByDueDateAscIdAsc(
            User assignedTo, Project project, List<OccurrenceStatus> statuses);

    @Query("""
            select (count(o) > 0) from ExecutionOccurrence o
            where o.assignedTo = :assignedTo
              and o.project = :project
              and o.fulfilledByRun.receivedAt >= :from
              and o.fulfilledByRun.receivedAt < :to
            """)
    boolean existsFulfilledForBusinessDate(
            @Param("assignedTo") User assignedTo,
            @Param("project") Project project,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    boolean existsByScheduleAndDueDate(ExecutionSchedule schedule, LocalDate dueDate);
}
