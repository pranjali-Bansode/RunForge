package com.runforge.backend.schedules;

import com.runforge.backend.jobs.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {
 @Mock ScheduledTaskRepository schedules; @Mock ScheduledTaskRunRepository runs; @Mock JobService jobs; @Mock JobRepository jobRepository; @org.mockito.Spy RecurrenceCalculator calculator=new RecurrenceCalculator();
 @InjectMocks ScheduleService service;
 private Map<String,Object> email(){return Map.of("recipient","a@example.com","subject","Hello","message","Message");}
 private ScheduleRequest once(Instant when){return new ScheduleRequest("Morning email",null,"SEND_EMAIL",email(),ScheduleKind.ONCE,null,null,when,null,null,null,null);}
 private ScheduleRequest recurring(){return new ScheduleRequest("Weekly content",null,"AI_CONTENT",Map.of("title","Summary","operation","KEY_POINT_EXTRACTION","inputText","source"),ScheduleKind.RECURRING,ScheduleRecurrence.WEEKLY,"Asia/Kolkata",null,LocalTime.of(9,0),null,1,null);}
 @Test void createsOneTimeScheduleWithDefaultTimezone(){when(schedules.save(any())).thenAnswer(i->i.getArgument(0));ScheduledTaskResponse response=service.create(once(Instant.now().plusSeconds(3600)));assertEquals("Asia/Kolkata",response.timezone());assertEquals(ScheduledTaskStatus.ACTIVE,response.status());assertNotNull(response.nextRunAt());}
 @Test void createsRecurringSchedule(){when(schedules.save(any())).thenAnswer(i->i.getArgument(0));ScheduledTaskResponse response=service.create(recurring());assertEquals(ScheduleRecurrence.WEEKLY,response.recurrence());assertTrue(response.nextRunAt().isAfter(Instant.now()));}
 @Test void rejectsUnsupportedTaskAndInvalidEmailPayload(){ScheduleRequest unsupported=new ScheduleRequest("unsupported",null,"GENERATE_DOCUMENT",Map.of(),ScheduleKind.ONCE,null,null,Instant.now().plusSeconds(100),null,null,null,null);assertEquals(400,assertThrows(ResponseStatusException.class,()->service.create(unsupported)).getStatusCode().value());ScheduleRequest invalid=new ScheduleRequest("bad",null,"SEND_EMAIL",Map.of("subject","s"),ScheduleKind.ONCE,null,null,Instant.now().plusSeconds(100),null,null,null,null);assertEquals(400,assertThrows(ResponseStatusException.class,()->service.create(invalid)).getStatusCode().value());}
 @Test void pausesResumesAndEditsSchedule(){ScheduleRequest initial=recurring();ScheduledTaskEntity e=entity(initial);when(schedules.findById(e.getId())).thenReturn(Optional.of(e));assertEquals(ScheduledTaskStatus.PAUSED,service.pause(e.getId()).status());assertEquals(ScheduledTaskStatus.ACTIVE,service.resume(e.getId()).status());ScheduleRequest edit=new ScheduleRequest("Updated",null,"SEND_EMAIL",email(),ScheduleKind.ONCE,null,"Asia/Kolkata",Instant.now().plusSeconds(7200),null,null,null,null);assertEquals("Updated",service.edit(e.getId(),edit).name());assertEquals(ScheduledTaskStatus.DISABLED,service.disable(e.getId()).status());}
 @Test void oneTimeExecutionCreatesNormalQueuedJobAndCompletesSchedule(){Instant occurrence=Instant.now().minusSeconds(1);ScheduleRequest req=once(Instant.now().minusSeconds(1));ScheduledTaskEntity e=entity(req);e.recordRun(Instant.EPOCH,occurrence,false,Instant.now());UUID jobId=UUID.randomUUID();JobEntity jobEntity=new JobEntity(jobId,"SEND_EMAIL",email(),JobStatus.QUEUED,Instant.now());when(schedules.lockDueIds(any())).thenReturn(List.of(e.getId()));when(schedules.findById(e.getId())).thenReturn(Optional.of(e));when(runs.existsBySchedule_IdAndScheduledOccurrence(e.getId(),occurrence)).thenReturn(false);when(runs.save(any())).thenAnswer(i->i.getArgument(0));when(jobs.createJob(any())).thenReturn(new JobResponse(jobId,"SEND_EMAIL",email(),JobStatus.QUEUED,Instant.now()));when(jobRepository.getReferenceById(jobId)).thenReturn(jobEntity);assertEquals(1,service.enqueueDue());assertEquals(ScheduledTaskStatus.COMPLETED,e.getStatus());verify(jobs).createJob(argThat(j->j.type().equals("SEND_EMAIL")&&j.payload().equals(email())));verify(runs).save(any(ScheduledTaskRunEntity.class));}
 @Test void uniqueOccurrenceAlreadyRecordedIsNotEnqueuedAgain(){Instant due=Instant.now().minusSeconds(10);ScheduleRequest req=once(Instant.now().plusSeconds(20));ScheduledTaskEntity e=entity(req);e.recordRun(Instant.EPOCH,due,false,Instant.now());when(schedules.lockDueIds(any())).thenReturn(List.of(e.getId()));when(schedules.findById(e.getId())).thenReturn(Optional.of(e));when(runs.existsBySchedule_IdAndScheduledOccurrence(e.getId(),due)).thenReturn(true);assertEquals(0,service.enqueueDue());verifyNoInteractions(jobs);}
 private ScheduledTaskEntity entity(ScheduleRequest r){Instant now=Instant.now();Instant first=r.firstRunAt()==null?now:r.firstRunAt();Instant next=r.scheduleKind()==ScheduleKind.ONCE?first:Instant.now().plusSeconds(600);return new ScheduledTaskEntity(UUID.randomUUID(),r.name(),r.description(),r.taskType(),new LinkedHashMap<>(r.payload()),r.scheduleKind(),r.recurrence(),r.timezone()==null?"Asia/Kolkata":r.timezone(),first,next,r.runAtLocalTime(),r.minuteOfHour(),r.dayOfWeek(),r.dayOfMonth(),ScheduledTaskStatus.ACTIVE,now);}
}
