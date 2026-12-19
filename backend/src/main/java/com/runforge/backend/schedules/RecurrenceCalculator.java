package com.runforge.backend.schedules;

import org.springframework.stereotype.Component;
import java.time.*;
import java.time.temporal.TemporalAdjusters;

@Component
public class RecurrenceCalculator {
 public Instant next(ScheduleRequest r, Instant after, ZoneId zone) {
  if(r.scheduleKind()==ScheduleKind.ONCE)return r.firstRunAt();
  ZonedDateTime local=after.atZone(zone);
  return switch(r.recurrence()) {
   case HOURLY -> { ZonedDateTime candidate=local.withMinute(r.minuteOfHour()).withSecond(0).withNano(0); if(!candidate.toInstant().isAfter(after))candidate=candidate.plusHours(1); yield candidate.toInstant(); }
   case DAILY -> nextLocalDate(local.toLocalDate(),r.runAtLocalTime(),after,zone,1,0);
   case WEEKLY -> { LocalDate d=local.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.of(r.dayOfWeek()))); Instant result=at(d,r.runAtLocalTime(),zone); if(!result.isAfter(after))d=d.plusWeeks(1); yield at(d,r.runAtLocalTime(),zone); }
   case MONTHLY -> { LocalDate d=local.toLocalDate().withDayOfMonth(1).withDayOfMonth(Math.min(r.dayOfMonth(),local.toLocalDate().lengthOfMonth())); Instant result=at(d,r.runAtLocalTime(),zone); if(!result.isAfter(after)){LocalDate m=local.toLocalDate().plusMonths(1);d=m.withDayOfMonth(Math.min(r.dayOfMonth(),m.lengthOfMonth()));} yield at(d,r.runAtLocalTime(),zone); }
  };
 }
 private Instant nextLocalDate(LocalDate date,LocalTime time,Instant after,ZoneId zone,int days,int ignored){Instant candidate=at(date,time,zone);return candidate.isAfter(after)?candidate:at(date.plusDays(days),time,zone);}
 // DST policy: gaps shift forward by ZoneRules.atZone; overlaps use the earlier offset.
 private Instant at(LocalDate date,LocalTime time,ZoneId zone){return ZonedDateTime.of(date,time,zone).toInstant();}
}
