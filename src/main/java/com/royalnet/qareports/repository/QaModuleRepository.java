package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.ProjectType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface QaModuleRepository extends JpaRepository<QaModule, Long> {

    Optional<QaModule> findByProjectAndName(Project project, String name);
    List<QaModule> findByProjectOrderByNameAsc(Project project);

    List<QaModule> findByProjectTypeOrderByUpdatedAtDesc(ProjectType projectType);

    List<QaModule> findByProjectTypeAndStatusOrderByUpdatedAtDesc(ProjectType projectType, ModuleStatus status);

    long countByProjectType(ProjectType projectType);

    long countByProjectTypeAndStatus(ProjectType projectType, ModuleStatus status);

    @Query("""
        SELECT m.status AS status, COUNT(m) AS total
        FROM QaModule m
        WHERE m.projectType = :projectType
        GROUP BY m.status
        """)
    List<Object[]> countGroupByStatus(ProjectType projectType);
}
