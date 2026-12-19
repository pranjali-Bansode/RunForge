package com.runforge.backend.schedules;

import java.time.*;
import java.util.Map;
import java.util.UUID;

public record ScheduledTaskResponse(UUID id,String name,String description,String taskType,Map<String,Object> payload,ScheduleKind scheduleKind,ScheduleRecurrence recurrence,String timezone,Instant firstRunAt,Instant nextRunAt,LocalTime runAtLocalTime,Integer minuteOfHour,Integer dayOfWeek,Integer dayOfMonth,ScheduledTaskStatus status,Instant lastRunAt,Instant createdAt,Instant updatedAt) {
 public static ScheduledTaskResponse from(ScheduledTaskEntity e){return new ScheduledTaskResponse(e.getId(),e.getName(),e.getDescription(),e.getTaskType(),e.getPayload(),e.getScheduleKind(),e.getRecurrence(),e.getTimezone(),e.getFirstRunAt(),e.getNextRunAt(),e.getRunAtLocalTime(),e.getMinuteOfHour(),e.getDayOfWeek(),e.getDayOfMonth(),e.getStatus(),e.getLastRunAt(),e.getCreatedAt(),e.getUpdatedAt());}
}
