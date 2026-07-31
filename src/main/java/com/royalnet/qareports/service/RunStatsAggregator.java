package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.StatsByProject;
import com.royalnet.qareports.dto.Dtos.StatsByUser;
import com.royalnet.qareports.dto.Dtos.StatsGeneral;
import com.royalnet.qareports.dto.Dtos.StatsTrendPoint;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.entity.User;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /**
     * Agrupa por usuario. Las corridas sin usuario caen en un grupo con
     * username y fullName nulos en vez de desaparecer: si se perdieran, la suma
     * de este bloque no cerraría con general.totalRuns.
     */
    public static List<StatsByUser> byUser(List<TestRun> runs) {
        Map<String, List<TestRun>> porClave = new LinkedHashMap<>();
        for (TestRun r : vigentes(runs)) {
            String clave = r.getUser() == null ? null : r.getUser().getUsername();
            porClave.computeIfAbsent(clave, k -> new ArrayList<>()).add(r);
        }

        return porClave.values().stream()
                .map(grupo -> {
                    User usuario = grupo.get(0).getUser();
                    return StatsByUser.builder()
                            .username(usuario == null ? null : usuario.getUsername())
                            .fullName(usuario == null ? null : usuario.getFullName())
                            .runs(grupo.size())
                            .passRate(tasaDe(grupo))
                            .build();
                })
                .sorted(Comparator.comparingLong(StatsByUser::getRuns).reversed()
                        .thenComparing(u -> u.getUsername() == null ? "" : u.getUsername()))
                .toList();
    }

    public static List<StatsByProject> byProject(List<TestRun> runs) {
        Map<Long, List<TestRun>> porProyecto = new LinkedHashMap<>();
        for (TestRun r : vigentes(runs)) {
            porProyecto.computeIfAbsent(r.getProject().getId(), k -> new ArrayList<>()).add(r);
        }

        return porProyecto.values().stream()
                .map(grupo -> StatsByProject.builder()
                        .projectId(grupo.get(0).getProject().getId())
                        .name(grupo.get(0).getProject().getName())
                        .runs(grupo.size())
                        .passRate(tasaDe(grupo))
                        .build())
                .sorted(Comparator.comparingLong(StatsByProject::getRuns).reversed()
                        .thenComparing(p -> p.getName() == null ? "" : p.getName()))
                .toList();
    }

    public static final int SEMANAS_TENDENCIA = 12;

    /**
     * Tasa de éxito y volumen por semana, hacia atrás desde `hoy`.
     *
     * `hoy` entra por parámetro y no sale de LocalDate.now() para que la ventana
     * sea testeable: un test atado al reloj real pasa hoy y falla en enero.
     *
     * Las semanas sin corridas se devuelven igual, en cero y con tasa nula. Si se
     * omitieran, el gráfico uniría dos puntos lejanos con una recta e inventaría
     * una tendencia que nadie midió.
     */
    public static List<StatsTrendPoint> trend(List<TestRun> runs, LocalDate hoy) {
        LocalDate semanaActual = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate primeraSemana = semanaActual.minusWeeks(SEMANAS_TENDENCIA - 1L);

        Map<LocalDate, List<TestRun>> porSemana = new HashMap<>();
        for (TestRun r : vigentes(runs)) {
            LocalDateTime cuando = r.getStartedAt() != null ? r.getStartedAt() : r.getReceivedAt();
            if (cuando == null) continue;
            LocalDate semana = cuando.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if (semana.isBefore(primeraSemana) || semana.isAfter(semanaActual)) continue;
            porSemana.computeIfAbsent(semana, k -> new ArrayList<>()).add(r);
        }

        List<StatsTrendPoint> puntos = new ArrayList<>(SEMANAS_TENDENCIA);
        for (int i = 0; i < SEMANAS_TENDENCIA; i++) {
            LocalDate semana = primeraSemana.plusWeeks(i);
            List<TestRun> grupo = porSemana.getOrDefault(semana, List.of());
            puntos.add(StatsTrendPoint.builder()
                    .weekStart(semana)
                    .runs(grupo.size())
                    .passRate(grupo.isEmpty() ? null : tasaDe(grupo))
                    .build());
        }
        return puntos;
    }

    /** Tasa de éxito de un grupo ya filtrado de descartadas. */
    static Double tasaDe(List<TestRun> grupo) {
        return passRate(
                grupo.stream().mapToLong(r -> n(r.getPassed())).sum(),
                grupo.stream().mapToLong(r -> n(r.getFailed())).sum());
    }
}
