package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionSchedule;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula las fechas de vencimiento que le corresponden a un ExecutionSchedule
 * dentro de un rango. Sin estado, sin Spring: se prueba directo.
 */
public final class OccurrenceGenerator {

    private OccurrenceGenerator() {}

    public static List<LocalDate> datesInRange(ExecutionSchedule schedule, LocalDate rangeFrom, LocalDate rangeTo) {
        LocalDate windowFrom = schedule.getStartDate().isAfter(rangeFrom) ? schedule.getStartDate() : rangeFrom;
        LocalDate cap = (schedule.getEndDate() != null && schedule.getEndDate().isBefore(rangeTo))
                ? schedule.getEndDate() : rangeTo;

        List<LocalDate> dates = new ArrayList<>();
        if (windowFrom.isAfter(cap)) return dates;

        switch (schedule.getRecurrenceType()) {
            case ONCE -> {
                LocalDate d = schedule.getStartDate();
                if (!d.isBefore(windowFrom) && !d.isAfter(cap)) dates.add(d);
            }
            case WEEKLY -> {
                for (LocalDate d = windowFrom; !d.isAfter(cap); d = d.plusDays(1)) {
                    if (schedule.getWeekdays().contains(d.getDayOfWeek())) dates.add(d);
                }
            }
            case MONTHLY -> {
                YearMonth m = YearMonth.from(windowFrom);
                YearMonth last = YearMonth.from(cap);
                while (!m.isAfter(last)) {
                    int day = Math.min(schedule.getDayOfMonth(), m.lengthOfMonth());
                    LocalDate d = m.atDay(day);
                    if (!d.isBefore(windowFrom) && !d.isAfter(cap)) dates.add(d);
                    m = m.plusMonths(1);
                }
            }
            case CUSTOM_INTERVAL -> {
                long stepDays = schedule.getIntervalDays();
                long daysBeforeWindow = ChronoUnit.DAYS.between(schedule.getStartDate(), windowFrom);
                long stepsToSkip = daysBeforeWindow > 0 ? (daysBeforeWindow + stepDays - 1) / stepDays : 0;
                for (LocalDate d = schedule.getStartDate().plusDays(stepsToSkip * stepDays); !d.isAfter(cap); d = d.plusDays(stepDays)) {
                    if (!d.isBefore(windowFrom)) dates.add(d);
                }
            }
        }
        return dates;
    }
}
