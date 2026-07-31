package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.StatsGeneral;
import com.royalnet.qareports.entity.TestRun;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RunStatsAggregatorTest {

    /** Corrida mínima: solo lo que las métricas leen. */
    static TestRun run(int passed, int failed, int skipped, Long durationMs) {
        return TestRun.builder()
                .passed(passed).failed(failed).skipped(skipped)
                .total(passed + failed + skipped).durationMs(durationMs)
                .build();
    }

    @Test
    void passRate_noCuentaLosSalteadosEnElDenominador() {
        // 8 pasaron, 2 fallaron, 90 salteados: la tasa es 80%, no 8%.
        StatsGeneral g = RunStatsAggregator.general(List.of(run(8, 2, 90, 1000L)));

        assertThat(g.getPassRate()).isCloseTo(0.8, within(0.0001));
    }

    @Test
    void passRate_esNuloCuandoNoSeEjecutoNada() {
        StatsGeneral g = RunStatsAggregator.general(List.of(run(0, 0, 5, 1000L)));

        assertThat(g.getPassRate()).isNull();
    }

    @Test
    void general_ignoraLasCorridasDescartadasPorElQa() {
        TestRun descartada = run(0, 10, 0, 1000L);
        descartada.setDiscardedByQa(true);

        StatsGeneral g = RunStatsAggregator.general(List.of(run(10, 0, 0, 1000L), descartada));

        assertThat(g.getTotalRuns()).isEqualTo(1);
        assertThat(g.getPassRate()).isEqualTo(1.0);
        assertThat(g.getFailed()).isZero();
    }

    @Test
    void general_cuentaLasCorridasQueTuvieronAlMenosUnFallo() {
        StatsGeneral g = RunStatsAggregator.general(List.of(
                run(10, 0, 0, 1000L), run(9, 1, 0, 1000L), run(8, 2, 0, 1000L)));

        assertThat(g.getTotalRuns()).isEqualTo(3);
        assertThat(g.getRunsWithFailures()).isEqualTo(2);
    }

    @Test
    void avgDurationMs_ignoraLasCorridasSinDuracion() {
        StatsGeneral g = RunStatsAggregator.general(List.of(
                run(1, 0, 0, 1000L), run(1, 0, 0, 3000L), run(1, 0, 0, null)));

        assertThat(g.getAvgDurationMs()).isEqualTo(2000L);
    }

    @Test
    void general_sinCorridasDevuelveCerosYNulos() {
        StatsGeneral g = RunStatsAggregator.general(List.of());

        assertThat(g.getTotalRuns()).isZero();
        assertThat(g.getPassRate()).isNull();
        assertThat(g.getAvgDurationMs()).isNull();
        assertThat(g.getPassed()).isZero();
    }

    static TestRun runDe(com.royalnet.qareports.entity.User usuario,
                         com.royalnet.qareports.entity.Project proyecto,
                         int passed, int failed) {
        TestRun r = run(passed, failed, 0, 1000L);
        r.setUser(usuario);
        r.setProject(proyecto);
        return r;
    }

    static com.royalnet.qareports.entity.User usuario(String username, String fullName) {
        return com.royalnet.qareports.entity.User.builder()
                .username(username).fullName(fullName).build();
    }

    static com.royalnet.qareports.entity.Project proyecto(Long id, String nombre) {
        return com.royalnet.qareports.entity.Project.builder().id(id).name(nombre).build();
    }

    @Test
    void byUser_agrupaPorUsuarioYCalculaSuTasa() {
        var nelson = usuario("nrosas", "Nelson Rosas");
        var ana = usuario("aperez", "Ana Pérez");

        var porUsuario = RunStatsAggregator.byUser(List.of(
                runDe(nelson, proyecto(1L, "ERP"), 9, 1),
                runDe(nelson, proyecto(1L, "ERP"), 9, 1),
                runDe(ana, proyecto(1L, "ERP"), 5, 5)));

        assertThat(porUsuario).hasSize(2);
        assertThat(porUsuario.get(0).getUsername()).isEqualTo("nrosas");
        assertThat(porUsuario.get(0).getRuns()).isEqualTo(2);
        assertThat(porUsuario.get(0).getPassRate()).isCloseTo(0.9, within(0.0001));
        assertThat(porUsuario.get(1).getPassRate()).isCloseTo(0.5, within(0.0001));
    }

    @Test
    void byUser_agrupaLasCorridasSinUsuarioEnLugarDePerderlas() {
        var nelson = usuario("nrosas", "Nelson Rosas");

        var porUsuario = RunStatsAggregator.byUser(List.of(
                runDe(nelson, proyecto(1L, "ERP"), 1, 0),
                runDe(null, proyecto(1L, "ERP"), 1, 0)));

        assertThat(porUsuario).hasSize(2);
        var huerfanas = porUsuario.stream().filter(u -> u.getUsername() == null).findFirst().orElseThrow();
        assertThat(huerfanas.getFullName()).isNull();
        assertThat(huerfanas.getRuns()).isEqualTo(1);
        // La suma por usuario tiene que cerrar con el total general.
        assertThat(porUsuario.stream().mapToLong(u -> u.getRuns()).sum()).isEqualTo(2);
    }

    @Test
    void byUser_ordenaPorCantidadYDesempataAlfabeticamente() {
        var ana = usuario("aperez", "Ana Pérez");
        var beto = usuario("bgomez", "Beto Gómez");

        var porUsuario = RunStatsAggregator.byUser(List.of(
                runDe(beto, proyecto(1L, "ERP"), 1, 0),
                runDe(ana, proyecto(1L, "ERP"), 1, 0)));

        assertThat(porUsuario).extracting(u -> u.getUsername()).containsExactly("aperez", "bgomez");
    }

    @Test
    void byProject_agrupaPorProyectoIgnorandoLasDescartadas() {
        var descartada = runDe(null, proyecto(2L, "Medical"), 0, 10);
        descartada.setDiscardedByQa(true);

        var porProyecto = RunStatsAggregator.byProject(List.of(
                runDe(null, proyecto(1L, "ERP"), 8, 2),
                runDe(null, proyecto(1L, "ERP"), 10, 0),
                descartada));

        assertThat(porProyecto).hasSize(1);
        assertThat(porProyecto.get(0).getProjectId()).isEqualTo(1L);
        assertThat(porProyecto.get(0).getName()).isEqualTo("ERP");
        assertThat(porProyecto.get(0).getRuns()).isEqualTo(2);
        assertThat(porProyecto.get(0).getPassRate()).isCloseTo(0.9, within(0.0001));
    }

    static TestRun runEn(java.time.LocalDateTime iniciada, int passed, int failed) {
        TestRun r = run(passed, failed, 0, 1000L);
        r.setStartedAt(iniciada);
        return r;
    }

    @Test
    void trend_devuelveSiempreDoceSemanasDeLaMasViejaALaMasNueva() {
        var tendencia = RunStatsAggregator.trend(List.of(), java.time.LocalDate.of(2026, 7, 31));

        assertThat(tendencia).hasSize(12);
        assertThat(tendencia.get(0).getWeekStart()).isBefore(tendencia.get(11).getWeekStart());
        // 31/7/2026 es viernes: su semana empieza el lunes 27.
        assertThat(tendencia.get(11).getWeekStart()).isEqualTo(java.time.LocalDate.of(2026, 7, 27));
    }

    @Test
    void trend_laSemanaSinCorridasVaEnCeroYConTasaNula() {
        // Una sola corrida, en la semana en curso: las 11 anteriores quedan vacías.
        var tendencia = RunStatsAggregator.trend(
                List.of(runEn(java.time.LocalDateTime.of(2026, 7, 29, 10, 0), 9, 1)),
                java.time.LocalDate.of(2026, 7, 31));

        assertThat(tendencia.get(11).getRuns()).isEqualTo(1);
        assertThat(tendencia.get(11).getPassRate()).isCloseTo(0.9, within(0.0001));
        assertThat(tendencia.get(10).getRuns()).isZero();
        assertThat(tendencia.get(10).getPassRate()).isNull();
    }

    @Test
    void trend_dejaFueraLasCorridasAnterioresALaVentana() {
        var vieja = runEn(java.time.LocalDateTime.of(2026, 1, 5, 10, 0), 10, 0);

        var tendencia = RunStatsAggregator.trend(List.of(vieja), java.time.LocalDate.of(2026, 7, 31));

        assertThat(tendencia.stream().mapToLong(p -> p.getRuns()).sum()).isZero();
    }

    @Test
    void trend_usaReceivedAtCuandoLaCorridaNoTraeStartedAt() {
        TestRun sinInicio = run(5, 5, 0, 1000L);
        sinInicio.setStartedAt(null);
        sinInicio.setReceivedAt(java.time.LocalDateTime.of(2026, 7, 29, 10, 0));

        var tendencia = RunStatsAggregator.trend(List.of(sinInicio), java.time.LocalDate.of(2026, 7, 31));

        assertThat(tendencia.get(11).getRuns()).isEqualTo(1);
    }
}
