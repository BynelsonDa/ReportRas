package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class ProjectRepositoryTest {

    @Autowired
    private ProjectRepository projects;

    @Test
    void guardaYEncuentraPorRepoUrl() {
        projects.save(Project.builder().name("ERP").repoUrl("https://git/erp.git").build());
        assertThat(projects.findByRepoUrl("https://git/erp.git")).isPresent();
        assertThat(projects.findByRepoUrl("https://git/otro.git")).isEmpty();
    }

    @Test
    void laRepoUrlEsUnica() {
        projects.save(Project.builder().name("ERP").repoUrl("https://git/erp.git").build());
        assertThatThrownBy(() -> {
            projects.saveAndFlush(Project.builder().name("Otro").repoUrl("https://git/erp.git").build());
        }).isInstanceOf(DataIntegrityViolationException.class);
    }
}
