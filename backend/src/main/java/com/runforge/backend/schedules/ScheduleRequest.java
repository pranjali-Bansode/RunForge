package com.runforge.backend.schedules;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Map;

public record ScheduleRequest(@NotBlank @Size(max=160) String name,@Size(max=2000) String description,@NotBlank String taskType,@NotNull Map<String,Object> payload,@NotNull ScheduleKind scheduleKind,ScheduleRecurrence recurrence,String timezone,Instant firstRunAt,LocalTime runAtLocalTime,Integer minuteOfHour,Integer dayOfWeek,Integer dayOfMonth) {}
