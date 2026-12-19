package com.runforge.backend.schedules;

import com.runforge.backend.jobs.JobEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="scheduled_task_runs", uniqueConstraints=@UniqueConstraint(name="uk_schedule_occurrence",columnNames={"schedule_id","scheduled_occurrence"}), indexes=@Index(name="idx_schedule_runs_schedule",columnList="schedule_id,scheduled_occurrence"))
public class ScheduledTaskRunEntity {
    @Id private UUID id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="schedule_id",nullable=false) private ScheduledTaskEntity schedule;
    @Column(name="scheduled_occurrence",nullable=false) private Instant scheduledOccurrence;
    @Column(name="enqueued_at") private Instant enqueuedAt;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="job_id",foreignKey=@ForeignKey(name="fk_schedule_run_job",foreignKeyDefinition="FOREIGN KEY (job_id) REFERENCES jobs(id) ON DELETE SET NULL")) private JobEntity job;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private ScheduledRunStatus status;
    @Column(name="error_reason",columnDefinition="text") private String errorReason;
    protected ScheduledTaskRunEntity(){}
    public ScheduledTaskRunEntity(UUID id,ScheduledTaskEntity schedule,Instant occurrence){this.id=id;this.schedule=schedule;this.scheduledOccurrence=occurrence;this.status=ScheduledRunStatus.ENQUEUED;}
    public void linkJob(JobEntity job,Instant at){this.job=job;this.enqueuedAt=at;this.status=ScheduledRunStatus.ENQUEUED;}
    public void fail(String message){this.status=ScheduledRunStatus.ERROR;this.errorReason=message;}
    public void skip(String message){this.status=ScheduledRunStatus.SKIPPED;this.errorReason=message;}
    public UUID getId(){return id;} public ScheduledTaskEntity getSchedule(){return schedule;} public Instant getScheduledOccurrence(){return scheduledOccurrence;} public Instant getEnqueuedAt(){return enqueuedAt;} public JobEntity getJob(){return job;} public ScheduledRunStatus getStatus(){return status;} public String getErrorReason(){return errorReason;}
}
