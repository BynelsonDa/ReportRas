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
        Notification n = Notification.builder().title("x").message("y").build();

        assertThat(n.isRead()).isFalse();
    }
}
