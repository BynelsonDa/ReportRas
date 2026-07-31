package com.royalnet.qareports.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.RunStats;
import com.royalnet.qareports.dto.Dtos.StatsGeneral;
import com.royalnet.qareports.dto.Dtos.StatsTrendPoint;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
class RunStatsJsonTest {

    @Autowired private ObjectMapper mapper;

    @Test
    void laSemanaSeSerializaComoFechaSinHora() throws Exception {
        StatsTrendPoint punto = StatsTrendPoint.builder()
                .weekStart(LocalDate.of(2026, 5, 11)).runs(9).passRate(0.91).build();

        assertThat(mapper.writeValueAsString(punto)).contains("\"weekStart\":\"2026-05-11\"");
    }

    @Test
    void elPassRateNuloViajaComoNullYNoComoCero() throws Exception {
        RunStats stats = RunStats.builder()
                .general(StatsGeneral.builder()
                        .totalRuns(0).passRate(null).runsWithFailures(0)
                        .avgDurationMs(null).passed(0).failed(0).skipped(0).build())
                .byUser(List.of()).byProject(List.of())
                .trend(List.of(StatsTrendPoint.builder()
                        .weekStart(LocalDate.of(2026, 5, 11)).runs(0).passRate(null).build()))
                .build();

        String json = mapper.writeValueAsString(stats);

        assertThat(json).contains("\"passRate\":null");
        assertThat(json).contains("\"avgDurationMs\":null");
        assertThat(json).doesNotContain("\"passRate\":0.0");
    }
}
