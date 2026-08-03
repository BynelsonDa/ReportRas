package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.RecurrenceType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.*;
import java.util.*;

@Entity @Table(name="execution_schedules")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExecutionSchedule {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="project_id",nullable=false) private Project project;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="module_id") private QaModule module;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="assigned_to",nullable=false) private User assignedTo;
 @Column(nullable=false,length=150) private String title;
 @Column(length=500) private String notes;
 @Enumerated(EnumType.STRING) @Column(name="recurrence_type",nullable=false) private RecurrenceType recurrenceType;
 @ElementCollection(fetch=FetchType.EAGER) @CollectionTable(name="execution_schedule_weekdays",joinColumns=@JoinColumn(name="schedule_id")) @Enumerated(EnumType.STRING) @Column(name="weekday") @Builder.Default private Set<DayOfWeek> weekdays=new HashSet<>();
 @Column(name="day_of_month") private Integer dayOfMonth;
 @Column(name="interval_days") private Integer intervalDays;
 @Column(name="start_date",nullable=false) private LocalDate startDate;
 @Column(name="end_date") private LocalDate endDate;
 @Column(nullable=false) @Builder.Default private boolean active=true;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="created_by") private User createdBy;
 @CreationTimestamp private LocalDateTime createdAt;
 @UpdateTimestamp private LocalDateTime updatedAt;
}
