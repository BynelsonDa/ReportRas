package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.StatsGeneral;
import com.royalnet.qareports.entity.TestRun;

import java.util.List;

/**
 * Agregación de métricas de corridas. Todo estático y sin dependencias: la
 * complejidad del feature vive acá y se prueba con listas armadas a mano, sin
 * Spring ni base de datos.
 */
public final class RunStatsAggregator {

    private RunStatsAggregator() {}

    /** Las corridas que el QA descartó en su equipo no cuentan en ninguna métrica. */
    public static List<TestRun> vigentes(List<TestRun> runs) {
        return runs.stream().filter(r -> !r.isDiscardedByQa()).toList();
    }

    /**
     * Los salteados quedan fuera del denominador: un test que no corrió no
     * aprobó ni falló. Es la misma regla que usa RunQA en main/results/metrics.js.
     * Devuelve null —y no cero— cuando no se ejecutó nada: cero significaría
     * "todo falló".
     */
    public static Double passRate(long passed, long failed) {
        long ejecutadas = passed + failed;
        return ejecutadas == 0 ? null : (double) passed / ejecutadas;
    }

    static long n(Integer valor) {
        return valor == null ? 0L : valor;
    }

    public static StatsGeneral general(List<TestRun> runs) {
        List<TestRun> vigentes = vigentes(runs);

        long passed = vigentes.stream().mapToLong(r -> n(r.getPassed())).sum();
        long failed = vigentes.stream().mapToLong(r -> n(r.getFailed())).sum();
        long skipped = vigentes.stream().mapToLong(r -> n(r.getSkipped())).sum();

        List<Long> duraciones = vigentes.stream()
                .map(TestRun::getDurationMs).filter(d -> d != null).toList();
        Long promedio = duraciones.isEmpty() ? null
                : Math.round(duraciones.stream().mapToLong(Long::longValue).average().orElse(0));

        return StatsGeneral.builder()
                .totalRuns(vigentes.size())
                .passRate(passRate(passed, failed))
                .runsWithFailures(vigentes.stream().filter(r -> n(r.getFailed()) > 0).count())
                .avgDurationMs(promedio)
                .passed(passed).failed(failed).skipped(skipped)
                .build();
    }
}
