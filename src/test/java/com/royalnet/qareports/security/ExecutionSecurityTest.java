package com.royalnet.qareports.security;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class ExecutionSecurityTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;

    private Long anaFixtureId;

    @BeforeEach
    void crearAnalistaParaNotificaciones() {
        if (userRepository.findByUsername("ana").isEmpty()) {
            anaFixtureId = userRepository.save(User.builder()
                    .username("ana")
                    .email("ana.task12@royalnet.test")
                    .password("irrelevant-for-mock-user")
                    .fullName("Ana Analista")
                    .role(UserRole.QA)
                    .active(true)
                    .build()).getId();
        }
    }

    @AfterEach
    void eliminarAnalistaDePrueba() {
        if (anaFixtureId != null) {
            userRepository.deleteById(anaFixtureId);
        }
    }

    @Test
    void verElCalendarioAnonimoQuedaRechazado() throws Exception {
        mvc.perform(get("/api/executions/occurrences?from=2026-08-01&to=2026-08-31"))
           .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "ana", roles = "QA")
    void unQaPuedeVerPeroNoProgramar() throws Exception {
        mvc.perform(get("/api/executions/occurrences?from=2026-08-01&to=2026-08-31"))
           .andExpect(status().isOk());
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    @WithMockUser(username = "ana", roles = "QA")
    void unQaNoVeEnHttpLasOcurrenciasDeOtroQa() throws Exception {
        LocalDate fecha = LocalDate.of(2026, 8, 12);
        User qaDos = userRepository.save(User.builder().username("qa-dos-http")
                .email("qa-dos-http@royalnet.test").password("hash").fullName("QA Dos")
                .role(UserRole.QA).active(true).build());
        Project proyecto = projectRepository.save(Project.builder().name("Proyecto HTTP")
                .repoUrl("https://git/http-scope").build());
        ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                .project(proyecto).assignedTo(qaDos).title("No visible")
                .recurrenceType(RecurrenceType.ONCE).startDate(fecha).build());
        occurrenceRepository.save(ExecutionOccurrence.builder().schedule(schedule).dueDate(fecha)
                .project(proyecto).assignedTo(qaDos).status(OccurrenceStatus.SCHEDULED).build());

        mvc.perform(get("/api/executions/occurrences?from=2026-08-12&to=2026-08-12"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data[*].assignedToId", not(hasItem(qaDos.getId().intValue()))));
    }

    @Test
    @WithMockUser(username = "infra", roles = {"INFRA", "QA"})
    void infraTambienPuedeProgramar() throws Exception {
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "ana", roles = "QA")
    void cadaQuienAdministraSusPropiasNotificaciones() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isOk());
    }

    @Test
    void lasNotificacionesAnonimasQuedanRechazadas() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
    }
}
