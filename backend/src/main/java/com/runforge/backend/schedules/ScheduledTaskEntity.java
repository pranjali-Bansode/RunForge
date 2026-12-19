package com.runforge.backend.schedules;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "scheduled_tasks", indexes = @Index(name = "idx_scheduled_tasks_due", columnList = "status,next_run_at"))
public class ScheduledTaskEntity {
    @Id private UUID id;
    @Column(nullable=false) private String name;
    @Column(columnDefinition="text") private String description;
    @Column(name="task_type", nullable=false) private String taskType;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb", nullable=false) private Map<String,Object> payload;
    @Enumerated(EnumType.STRING) @Column(name="schedule_kind", nullable=false) private ScheduleKind scheduleKind;
    @Enumerated(EnumType.STRING) private ScheduleRecurrence recurrence;
    @Column(nullable=false) private String timezone;
    @Column(name="first_run_at", nullable=false) private Instant firstRunAt;
    @Column(name="next_run_at") private Instant nextRunAt;
    @Column(name="run_at_local_time") private LocalTime runAtLocalTime;
    @Column(name="minute_of_hour") private Integer minuteOfHour;
    @Column(name="day_of_week") private Integer dayOfWeek;
    @Column(name="day_of_month") private Integer dayOfMonth;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private ScheduledTaskStatus status;
    @Column(name="last_run_at") private Instant lastRunAt;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    @Column(name="updated_at",nullable=false) private Instant updatedAt;
    @Version private long version;
    protected ScheduledTaskEntity() {}
    public ScheduledTaskEntity(UUID id,String name,String description,String taskType,Map<String,Object> payload,ScheduleKind kind,ScheduleRecurrence recurrence,String timezone,Instant firstRunAt,Instant nextRunAt,LocalTime localTime,Integer minute,Integer weekday,Integer monthday,ScheduledTaskStatus status,Instant now) {
        this.id=id; this.name=name; this.description=description; this.taskType=taskType; this.payload=payload; this.scheduleKind=kind; this.recurrence=recurrence; this.timezone=timezone; this.firstRunAt=firstRunAt; this.nextRunAt=nextRunAt; this.runAtLocalTime=localTime; this.minuteOfHour=minute; this.dayOfWeek=weekday; this.dayOfMonth=monthday; this.status=status; this.createdAt=now; this.updatedAt=now;
    }
    public void edit(String name,String description,String taskType,Map<String,Object> payload,ScheduleKind kind,ScheduleRecurrence recurrence,String timezone,Instant firstRunAt,Instant nextRunAt,LocalTime localTime,Integer minute,Integer weekday,Integer monthday,Instant now) {
        this.name=name; this.description=description; this.taskType=taskType; this.payload=payload; this.scheduleKind=kind; this.recurrence=recurrence; this.timezone=timezone; this.firstRunAt=firstRunAt; this.nextRunAt=nextRunAt; this.runAtLocalTime=localTime; this.minuteOfHour=minute; this.dayOfWeek=weekday; this.dayOfMonth=monthday; if(this.status!=ScheduledTaskStatus.PAUSED) this.status=kind==ScheduleKind.ONCE && nextRunAt==null?ScheduledTaskStatus.COMPLETED:ScheduledTaskStatus.ACTIVE; this.updatedAt=now;
    }
    public void setStatus(ScheduledTaskStatus status,Instant now){this.status=status;this.updatedAt=now;}
    public void recordRun(Instant occurrence,Instant next,boolean complete,Instant now){this.lastRunAt=occurrence;this.nextRunAt=next;if(complete)this.status=ScheduledTaskStatus.COMPLETED;this.updatedAt=now;}
    public UUID getId(){return id;} public String getName(){return name;} public String getDescription(){return description;} public String getTaskType(){return taskType;} public Map<String,Object> getPayload(){return payload;} public ScheduleKind getScheduleKind(){return scheduleKind;} public ScheduleRecurrence getRecurrence(){return recurrence;} public String getTimezone(){return timezone;} public Instant getFirstRunAt(){return firstRunAt;} public Instant getNextRunAt(){return nextRunAt;} public LocalTime getRunAtLocalTime(){return runAtLocalTime;} public Integer getMinuteOfHour(){return minuteOfHour;} public Integer getDayOfWeek(){return dayOfWeek;} public Integer getDayOfMonth(){return dayOfMonth;} public ScheduledTaskStatus getStatus(){return status;} public Instant getLastRunAt(){return lastRunAt;} public Instant getCreatedAt(){return createdAt;} public Instant getUpdatedAt(){return updatedAt;}
}
