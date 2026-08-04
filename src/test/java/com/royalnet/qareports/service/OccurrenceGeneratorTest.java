package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.RecurrenceType;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OccurrenceGeneratorTest {

    private ExecutionSchedule.ExecutionScheduleBuilder base() {
        return ExecutionSchedule.builder().recurrenceType(RecurrenceType.ONCE);
    }

    @Test
    void unaVezSoloDevuelveLaFechaSiCaeDentroDelRango() {
        ExecutionSchedule s = base().startDate(LocalDate.of(2026, 8, 10)).build();

        assertThat(OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31)))
                .containsExactly(LocalDate.of(2026, 8, 10));

        assertThat(OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)))
                .isEmpty();
    }

    @Test
    void semanalDevuelveSoloLosDiasElegidosEnOrdenCronologico() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.WEEKLY)
                .startDate(LocalDate.of(2026, 8, 1))
                .weekdays(Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 14));

        assertThat(fechas).allMatch(d -> d.getDayOfWeek() == DayOfWeek.MONDAY || d.getDayOfWeek() == DayOfWeek.WEDNESDAY);
        assertThat(fechas).containsExactly(
                LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 5),
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 12));
    }

    @Test
    void mensualUsaElUltimoDiaDelMesCuandoElElegidoNoExiste() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.MONTHLY)
                .startDate(LocalDate.of(2026, 1, 1))
                .dayOfMonth(31)
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 28));

        assertThat(fechas).containsExactly(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28));
    }

    @Test
    void cadaNDiasArrancaEnElPrimerCicloDentroDelRangoSinRepetirDesdeElInicio() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.CUSTOM_INTERVAL)
                .startDate(LocalDate.of(2026, 8, 1))
                .intervalDays(3)
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 16));

        assertThat(fechas).containsExactly(
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 16));
    }

    @Test
    void laFechaDeFinCortaLaGeneracion() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.WEEKLY)
                .startDate(LocalDate.of(2026, 8, 1))
                .endDate(LocalDate.of(2026, 8, 5))
                .weekdays(Set.of(DayOfWeek.MONDAY))
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));

        assertThat(fechas).containsExactly(LocalDate.of(2026, 8, 3));
    }

    @Test
    void unRangoCompletamenteAnteriorAlInicioNoDevuelveNada() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.WEEKLY)
                .startDate(LocalDate.of(2026, 8, 15))
                .weekdays(Set.of(DayOfWeek.MONDAY))
                .build();

        assertThat(OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10))).isEmpty();
    }
}
