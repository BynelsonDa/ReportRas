package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TestRunRepository extends JpaRepository<TestRun, Long> {
    Optional<TestRun> findByProjectAndRunId(Project project, String runId);
}
