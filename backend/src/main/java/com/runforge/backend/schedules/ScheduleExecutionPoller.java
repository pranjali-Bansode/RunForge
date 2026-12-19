package com.runforge.backend.schedules;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ScheduleExecutionPoller {
 private static final Logger log=LoggerFactory.getLogger(ScheduleExecutionPoller.class);
 private final ScheduleService service;
 public ScheduleExecutionPoller(ScheduleService service){this.service=service;}
 @Scheduled(fixedDelayString="${runforge.schedules.poll-delay-ms:1000}")
 public void enqueueDueSchedules(){try{service.enqueueDue();}catch(Exception e){log.error("Scheduled task polling failed; due occurrences will be retried on the next poll.",e);}}
}
