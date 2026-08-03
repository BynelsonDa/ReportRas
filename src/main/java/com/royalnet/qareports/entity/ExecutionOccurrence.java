package com.royalnet.qareports.entity;
import com.royalnet.qareports.enums.OccurrenceStatus;
import jakarta.persistence.*;
import lombok.*;
import java.time.*;
@Entity @Table(name="execution_occurrences",uniqueConstraints=@UniqueConstraint(name="uk_occurrence_schedule_date",columnNames={"schedule_id","due_date"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExecutionOccurrence {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="schedule_id",nullable=false) private ExecutionSchedule schedule;
 @Column(name="due_date",nullable=false) private LocalDate dueDate;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="project_id",nullable=false) private Project project;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="module_id") private QaModule module;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="assigned_to",nullable=false) private User assignedTo;
 @Enumerated(EnumType.STRING) @Column(nullable=false) @Builder.Default private OccurrenceStatus status=OccurrenceStatus.SCHEDULED;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="fulfilled_by_run_id") private TestRun fulfilledByRun;
 private LocalDateTime fulfilledAt,notifiedDueAt,notifiedOverdueAt;
}
