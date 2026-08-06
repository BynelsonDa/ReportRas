package com.royalnet.qareports.entity;
import com.royalnet.qareports.enums.NotificationType;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
@Entity @Table(name="notifications") @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Notification {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="recipient_id",nullable=false) private User recipient;
 @Enumerated(EnumType.STRING) @Column(nullable=false) private NotificationType type;
 @Column(nullable=false,length=150) private String title;
 @Column(nullable=false,length=500) private String message;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="schedule_id") private ExecutionSchedule schedule;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="occurrence_id") private ExecutionOccurrence occurrence;
 @Column(name="target_date") private LocalDate targetDate;
 @Column(nullable=false) @Builder.Default private boolean read=false;
 private LocalDateTime createdAt;
}
