package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.*;
import com.royalnet.qareports.service.ExecutionScheduleService;
import com.royalnet.qareports.service.NotificationService;
import com.royalnet.qareports.service.OccurrenceMaterializer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional
public class ExecutionScheduleServiceImpl implements ExecutionScheduleService {

    private final ExecutionScheduleRepository scheduleRepository;
    private final ExecutionOccurrenceRepository occurrenceRepository;
    private final ProjectRepository projectRepository;
    private final QaModuleRepository moduleRepository;
    private final UserRepository userRepository;
    private final OccurrenceMaterializer materializer;
    private final NotificationService notificationService;
    private final Clock businessClock;

    @Override
    public ScheduleView createSchedule(ScheduleRequest request, String username) {
        Project project = projectRepository.findById(request.getProjectId())
                .orElseThrow(() -> new ResourceNotFoundException("Proyecto no encontrado"));
        QaModule module = resolveModule(request.getModuleId(), project);
        User assignedTo = resolveAssignee(request.getAssignedToId());
        validateRecurrence(request);
        User createdBy = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        ExecutionSchedule schedule = ExecutionSchedule.builder()
                .project(project).module(module).assignedTo(assignedTo)
                .title(request.getTitle()).notes(request.getNotes())
                .recurrenceType(request.getRecurrenceType())
                .weekdays(mutableWeekdays(request.getWeekdays()))
                .dayOfMonth(request.getDayOfMonth())
                .intervalDays(request.getIntervalDays())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .createdBy(createdBy)
                .build();

        schedule = scheduleRepository.save(schedule);
        materializer.extendWindow(schedule);
        notificationService.notifyAssigned(schedule, scheduledTargetDate(schedule));
        return toView(schedule);
    }

    @Override
    public ScheduleView updateSchedule(Long id, ScheduleRequest request) {
        ExecutionSchedule schedule = findOrThrow(id);
        ScheduleSnapshot previous = snapshot(schedule);
        User previousAssignee = schedule.getAssignedTo();
        LocalDate previousTargetDate = scheduledTargetDate(schedule);
        Project project = projectRepository.findById(request.getProjectId())
                .orElseThrow(() -> new ResourceNotFoundException("Proyecto no encontrado"));
        QaModule module = resolveModule(request.getModuleId(), project);
        User assignedTo = resolveAssignee(request.getAssignedToId());
        validateRecurrence(request);

        schedule.setProject(project);
        schedule.setModule(module);
        schedule.setAssignedTo(assignedTo);
        schedule.setTitle(request.getTitle());
        schedule.setNotes(request.getNotes());
        schedule.setRecurrenceType(request.getRecurrenceType());
        schedule.setWeekdays(mutableWeekdays(request.getWeekdays()));
        schedule.setDayOfMonth(request.getDayOfMonth());
        schedule.setIntervalDays(request.getIntervalDays());
        schedule.setStartDate(request.getStartDate());
        schedule.setEndDate(request.getEndDate());

        schedule = scheduleRepository.save(schedule);
        if (schedule.isActive()) {
            materializer.regenerateFuture(schedule);
        }
        ScheduleSnapshot updated = snapshot(schedule);
        if (!previous.equals(updated)) {
            LocalDate updatedTargetDate = scheduledTargetDate(schedule);
            if (!previous.assignedToId().equals(updated.assignedToId())) {
                notificationService.notifyRemoved(schedule, previousAssignee, previousTargetDate);
                notificationService.notifyAssigned(schedule, updatedTargetDate);
            } else {
                notificationService.notifyUpdated(schedule, updatedTargetDate);
            }
        }
        return toView(schedule);
    }

    @Override
    public ScheduleView setActive(Long id, boolean active) {
        ExecutionSchedule schedule = findOrThrow(id);
        if (schedule.isActive() == active) {
            return toView(schedule);
        }
        LocalDate previousTargetDate = scheduledTargetDate(schedule);
        schedule.setActive(active);
        schedule = scheduleRepository.save(schedule);

        if (active) {
            materializer.reactivateFuture(schedule);
            notificationService.notifyReactivated(schedule, scheduledTargetDate(schedule));
        } else {
            List<ExecutionOccurrence> futureOccurrences = occurrenceRepository
                    .findByScheduleAndDueDateGreaterThanEqualAndStatus(
                            schedule, LocalDate.now(businessClock), OccurrenceStatus.SCHEDULED);
            futureOccurrences.forEach(occurrence -> occurrence.setStatus(OccurrenceStatus.CANCELLED));
            occurrenceRepository.saveAll(futureOccurrences);
            notificationService.notifyCancelled(schedule, previousTargetDate);
        }
        return toView(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleView> listSchedules(
            Long projectId, Long assignedToId, String requester, boolean canSeeAll) {
        List<ExecutionSchedule> visible = canSeeAll
                ? scheduleRepository.findAll()
                : scheduleRepository.findByAssignedTo(resolveRequester(requester));

        return visible.stream()
                .filter(schedule -> projectId == null || schedule.getProject().getId().equals(projectId))
                .filter(schedule -> !canSeeAll || assignedToId == null
                        || schedule.getAssignedTo().getId().equals(assignedToId))
                .sorted(Comparator.comparing(ExecutionSchedule::getCreatedAt).reversed())
                .map(this::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OccurrenceView> listOccurrences(
            LocalDate from, LocalDate to, String requester, boolean canSeeAll) {
        if (to.isBefore(from)) {
            throw new BadRequestException("La fecha final no puede ser anterior a la inicial");
        }
        List<ExecutionOccurrence> visible = canSeeAll
                ? occurrenceRepository.findByDueDateBetweenOrderByDueDateAsc(from, to)
                : occurrenceRepository.findByDueDateBetweenAndAssignedToOrderByDueDateAsc(
                        from, to, resolveRequester(requester));

        return visible.stream()
                .map(this::toOccurrenceView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RunProjectRef> listProjects() {
        return projectRepository.findAll().stream()
                .filter(Project::isActive)
                .sorted(Comparator.comparing(Project::getName))
                .map(project -> RunProjectRef.builder()
                        .id(project.getId())
                        .name(project.getName())
                        .repoUrl(project.getRepoUrl())
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AssignableUserView> listAssignableUsers() {
        return userRepository.findByActiveTrueAndRoleIn(List.of(UserRole.QA)).stream()
                .sorted(Comparator.comparing(User::getFullName))
                .map(user -> AssignableUserView.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .fullName(user.getFullName())
                        .build())
                .toList();
    }

    private ExecutionSchedule findOrThrow(Long id) {
        return scheduleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Programación no encontrada: " + id));
    }

    private User resolveRequester(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));
    }

    private QaModule resolveModule(Long moduleId, Project project) {
        if (moduleId == null) {
            return null;
        }
        QaModule module = moduleRepository.findById(moduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Módulo no encontrado"));
        if (module.getProject() == null || !module.getProject().getId().equals(project.getId())) {
            throw new BadRequestException("El módulo no pertenece al proyecto seleccionado");
        }
        return module;
    }

    private User resolveAssignee(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario asignado no encontrado"));
        if (!user.isActive()) {
            throw new BadRequestException("El usuario asignado está inactivo");
        }
        if (user.getRole() != UserRole.QA) {
            throw new BadRequestException("Solo se pueden asignar usuarios QA");
        }
        return user;
    }

    private void validateRecurrence(ScheduleRequest request) {
        switch (request.getRecurrenceType()) {
            case WEEKLY -> {
                if (request.getWeekdays() == null || request.getWeekdays().isEmpty()) {
                    throw new BadRequestException("Elegí al menos un día de la semana");
                }
            }
            case MONTHLY -> {
                if (request.getDayOfMonth() == null) {
                    throw new BadRequestException("Indicá el día del mes");
                }
            }
            case CUSTOM_INTERVAL -> {
                if (request.getIntervalDays() == null || request.getIntervalDays() < 1) {
                    throw new BadRequestException("Indicá cada cuántos días se repite");
                }
            }
            case ONCE -> {
                // No additional recurrence fields are required.
            }
        }
        if (request.getEndDate() != null && request.getEndDate().isBefore(request.getStartDate())) {
            throw new BadRequestException("La fecha de fin no puede ser anterior al inicio");
        }
    }

    private Set<java.time.DayOfWeek> mutableWeekdays(Set<java.time.DayOfWeek> weekdays) {
        return weekdays != null ? new HashSet<>(weekdays) : new HashSet<>();
    }

    private LocalDate scheduledTargetDate(ExecutionSchedule schedule) {
        LocalDate today = LocalDate.now(businessClock);
        return occurrenceRepository
                .findFirstByScheduleAndDueDateGreaterThanEqualAndStatusOrderByDueDateAsc(
                        schedule, today, OccurrenceStatus.SCHEDULED)
                .map(ExecutionOccurrence::getDueDate)
                .orElse(schedule.getStartDate());
    }

    private ScheduleSnapshot snapshot(ExecutionSchedule schedule) {
        return new ScheduleSnapshot(
                schedule.getProject().getId(),
                schedule.getModule() != null ? schedule.getModule().getId() : null,
                schedule.getAssignedTo().getId(),
                schedule.getTitle(),
                schedule.getNotes(),
                schedule.getRecurrenceType(),
                Set.copyOf(schedule.getWeekdays()),
                schedule.getDayOfMonth(),
                schedule.getIntervalDays(),
                schedule.getStartDate(),
                schedule.getEndDate(),
                schedule.isActive());
    }

    private record ScheduleSnapshot(
            Long projectId,
            Long moduleId,
            Long assignedToId,
            String title,
            String notes,
            com.royalnet.qareports.enums.RecurrenceType recurrenceType,
            Set<DayOfWeek> weekdays,
            Integer dayOfMonth,
            Integer intervalDays,
            LocalDate startDate,
            LocalDate endDate,
            boolean active) {
    }

    private ScheduleView toView(ExecutionSchedule schedule) {
        return ScheduleView.builder()
                .id(schedule.getId())
                .projectId(schedule.getProject().getId())
                .projectName(schedule.getProject().getName())
                .moduleId(schedule.getModule() != null ? schedule.getModule().getId() : null)
                .moduleName(schedule.getModule() != null ? schedule.getModule().getName() : null)
                .assignedToId(schedule.getAssignedTo().getId())
                .assignedToName(schedule.getAssignedTo().getFullName())
                .title(schedule.getTitle())
                .notes(schedule.getNotes())
                .recurrenceType(schedule.getRecurrenceType())
                .weekdays(schedule.getWeekdays())
                .dayOfMonth(schedule.getDayOfMonth())
                .intervalDays(schedule.getIntervalDays())
                .startDate(schedule.getStartDate())
                .endDate(schedule.getEndDate())
                .active(schedule.isActive())
                .createdByName(schedule.getCreatedBy() != null ? schedule.getCreatedBy().getFullName() : null)
                .createdAt(schedule.getCreatedAt())
                .build();
    }

    private OccurrenceView toOccurrenceView(ExecutionOccurrence occurrence) {
        return OccurrenceView.builder()
                .id(occurrence.getId())
                .dueDate(occurrence.getDueDate())
                .scheduleId(occurrence.getSchedule().getId())
                .title(occurrence.getSchedule().getTitle())
                .notes(occurrence.getSchedule().getNotes())
                .projectId(occurrence.getProject().getId())
                .projectName(occurrence.getProject().getName())
                .moduleId(occurrence.getModule() != null ? occurrence.getModule().getId() : null)
                .moduleName(occurrence.getModule() != null ? occurrence.getModule().getName() : null)
                .assignedToId(occurrence.getAssignedTo().getId())
                .assignedToName(occurrence.getAssignedTo().getFullName())
                .status(occurrence.getStatus())
                .fulfilledByRunId(occurrence.getFulfilledByRun() != null ? occurrence.getFulfilledByRun().getId() : null)
                .fulfilledAt(occurrence.getFulfilledAt())
                .build();
    }
}
