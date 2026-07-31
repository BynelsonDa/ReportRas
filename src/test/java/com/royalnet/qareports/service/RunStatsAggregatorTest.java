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
}
