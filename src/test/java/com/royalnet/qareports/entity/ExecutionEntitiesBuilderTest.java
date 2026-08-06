package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionEntitiesBuilderTest {

    @Test
    void unScheduleNuevoNaceActivo() {
        ExecutionSchedule s = ExecutionSchedule.builder()
                .recurrenceType(RecurrenceType.ONCE)
                .startDate(LocalDate.now())
                .build();

        assertThat(s.isActive()).isTrue();
        assertThat(s.getWeekdays()).isEmpty();
    }

    @Test
    void unaOcurrenciaNuevaNaceProgramada() {
        ExecutionOccurrence o = ExecutionOccurrence.builder()
                .dueDate(LocalDate.now())
                .build();

        assertThat(o.getStatus()).isEqualTo(OccurrenceStatus.SCHEDULED);
    }

    @Test
    void unaNotificacionNuevaNaceNoLeida() {
        ExecutionSchedule schedule = ExecutionSchedule.builder().title("Regresión").build();
        LocalDate targetDate = LocalDate.now().plusDays(1);
        Notification n = Notification.builder().title("x").message("y")
                .schedule(schedule).targetDate(targetDate).build();

        assertThat(n.isRead()).isFalse();
        assertThat(n.getSchedule()).isSameAs(schedule);
        assertThat(n.getTargetDate()).isEqualTo(targetDate);
    }
}
