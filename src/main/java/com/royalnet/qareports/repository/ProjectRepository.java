package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {
    Optional<Project> findByRepoUrl(String repoUrl);
}
