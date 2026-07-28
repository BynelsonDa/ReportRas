package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.entity.TestResult;
import com.royalnet.qareports.entity.TestRun;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TestResultRepository extends JpaRepository<TestResult, Long> {
    List<TestResult> findByModule(QaModule module);

    /** Los resultados de una corrida, en el orden en que se ingirieron. */
    @EntityGraph(attributePaths = {"module"})
    List<TestResult> findByRunOrderByIdAsc(TestRun run);
}
