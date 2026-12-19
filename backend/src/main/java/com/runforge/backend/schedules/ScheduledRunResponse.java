package com.runforge.backend.schedules;

import com.runforge.backend.jobs.JobStatus;
import java.time.Instant;
import java.util.UUID;

public record ScheduledRunResponse(UUID id,UUID scheduleId,Instant scheduledOccurrence,Instant enqueuedAt,UUID jobId,JobStatus jobStatus,ScheduledRunStatus status,String errorReason) { public static ScheduledRunResponse from(ScheduledTaskRunEntity e){return new ScheduledRunResponse(e.getId(),e.getSchedule().getId(),e.getScheduledOccurrence(),e.getEnqueuedAt(),e.getJob()==null?null:e.getJob().getId(),e.getJob()==null?null:e.getJob().getStatus(),e.getStatus(),e.getErrorReason());} }
