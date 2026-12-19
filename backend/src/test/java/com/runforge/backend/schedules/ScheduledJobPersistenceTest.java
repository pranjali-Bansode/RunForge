package com.runforge.backend.schedules;

import com.runforge.backend.email.EmailSendRequest;
import com.runforge.backend.email.EmailSendingService;
import com.runforge.backend.jobs.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class ScheduledJobPersistenceTest {
 @Autowired ScheduleService scheduler;
 @Autowired ScheduledTaskRepository schedules;
 @Autowired ScheduledTaskRunRepository runs;
 @Autowired JobRepository jobs;
 @Autowired EmailJobWorker emailWorker;
 @Autowired EntityManager entityManager;
 @MockitoBean EmailSendingService emailSendingService;

 @Test @Transactional void persistsScheduleRunAcrossEntityManagerReloadAndExistingWorkerProcessesItsJob(){
  Instant now=Instant.now();Map<String,Object> payload=new LinkedHashMap<>();payload.put("recipient","scheduled@example.com");payload.put("subject","Scheduled");payload.put("message","Hello");
  ScheduledTaskEntity schedule=new ScheduledTaskEntity(UUID.randomUUID(),"Persisted schedule",null,"SEND_EMAIL",payload,ScheduleKind.ONCE,null,"Asia/Kolkata",now.minusSeconds(60),now.minusSeconds(1),null,null,null,null,ScheduledTaskStatus.ACTIVE,now.minusSeconds(60));
  schedules.saveAndFlush(schedule);UUID scheduleId=schedule.getId();entityManager.clear();
  assertEquals(ScheduledTaskStatus.ACTIVE,schedules.findById(scheduleId).orElseThrow().getStatus());

  assertEquals(1,scheduler.enqueueDue());
  ScheduledTaskRunEntity run=runs.findBySchedule_IdOrderByScheduledOccurrenceDesc(scheduleId,org.springframework.data.domain.PageRequest.of(0,5)).getContent().getFirst();
  assertNotNull(run.getJob());assertEquals(JobStatus.QUEUED,run.getJob().getStatus());assertEquals("SEND_EMAIL",run.getJob().getType());

  entityManager.flush();entityManager.clear();JobEntity queued=jobs.findById(run.getJob().getId()).orElseThrow();
  assertEquals(JobStatus.QUEUED,queued.getStatus());
  emailWorker.processEmailJobs();
  assertEquals(JobStatus.COMPLETED,jobs.findById(queued.getId()).orElseThrow().getStatus());
  verify(emailSendingService).sendEmail(new EmailSendRequest("scheduled@example.com","Scheduled","Hello"));
  assertEquals(ScheduledTaskStatus.DISABLED,scheduler.disable(scheduleId).status());
  jobs.deleteById(queued.getId());entityManager.flush();entityManager.clear();
  assertTrue(schedules.findById(scheduleId).isPresent());
  ScheduledTaskRunEntity retained=runs.findBySchedule_IdOrderByScheduledOccurrenceDesc(scheduleId,org.springframework.data.domain.PageRequest.of(0,5)).getContent().getFirst();
  assertEquals(ScheduledRunStatus.ENQUEUED,retained.getStatus());assertNull(retained.getJob());
 }
}
