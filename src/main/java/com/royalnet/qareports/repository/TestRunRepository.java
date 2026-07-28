package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TestRunRepository extends JpaRepository<TestRun, Long> {

    Optional<TestRun> findByProjectAndRunId(Project project, String runId);

    // El @EntityGraph trae proyecto y usuario en la misma consulta: sin él, una
    // página de 20 corridas dispara 40 consultas extra. Es seguro paginar con él
    // porque ambas son @ManyToOne (to-one): el join no multiplica filas.
    // findAll(Pageable) viene heredado y NO respeta @EntityGraph; por eso findAllBy.
    @EntityGraph(attributePaths = {"project", "user"})
    Page<TestRun> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = {"project", "user"})
    Page<TestRun> findByProjectId(Long projectId, Pageable pageable);

    @EntityGraph(attributePaths = {"project", "user"})
    Optional<TestRun> findWithProjectAndUserById(Long id);
}
