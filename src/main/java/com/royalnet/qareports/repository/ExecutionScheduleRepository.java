package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExecutionScheduleRepository extends JpaRepository<ExecutionSchedule, Long> {
    List<ExecutionSchedule> findByActiveTrue();
    List<ExecutionSchedule> findByAssignedTo(User assignedTo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ExecutionSchedule s where s.id = :id")
    Optional<ExecutionSchedule> findByIdForUpdate(@Param("id") Long id);
}
