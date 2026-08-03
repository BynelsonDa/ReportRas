package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExecutionScheduleRepository extends JpaRepository<ExecutionSchedule, Long> {
    List<ExecutionSchedule> findByActiveTrue();
}
