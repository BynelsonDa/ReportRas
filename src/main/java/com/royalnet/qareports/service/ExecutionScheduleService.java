package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.*;

import java.time.LocalDate;
import java.util.List;

public interface ExecutionScheduleService {
    ScheduleView createSchedule(ScheduleRequest request, String username);
    ScheduleView updateSchedule(Long id, ScheduleRequest request);
    ScheduleView setActive(Long id, boolean active);
    List<ScheduleView> listSchedules(
            Long projectId, Long assignedToId, String requester, boolean canSeeAll);
    List<OccurrenceView> listOccurrences(
            LocalDate from, LocalDate to, String requester, boolean canSeeAll);
    List<RunProjectRef> listProjects();
    List<AssignableUserView> listAssignableUsers();
}
