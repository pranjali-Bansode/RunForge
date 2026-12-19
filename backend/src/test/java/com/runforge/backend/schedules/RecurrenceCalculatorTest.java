package com.runforge.backend.schedules;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class RecurrenceCalculatorTest {
 private final RecurrenceCalculator calculator=new RecurrenceCalculator();
 private ScheduleRequest request(ScheduleRecurrence recurrence,LocalTime time,Integer minute,Integer weekday,Integer day){return new ScheduleRequest("test",null,"AI_CONTENT",Map.of("title","t","operation","KEY_POINT_EXTRACTION","inputText","x"),ScheduleKind.RECURRING,recurrence,"Asia/Kolkata",null,time,minute,weekday,day);}
 @Test void calculatesHourlyAndDailyInRequestedZone(){Instant after=Instant.parse("2026-01-01T10:20:00Z");assertEquals(Instant.parse("2026-01-01T11:15:00Z"),calculator.next(request(ScheduleRecurrence.HOURLY,null,15,null,null),after,ZoneId.of("UTC")));assertEquals(Instant.parse("2026-01-02T04:30:00Z"),calculator.next(request(ScheduleRecurrence.DAILY,LocalTime.of(10,0),null,null,null),after,ZoneId.of("Asia/Kolkata")));}
 @Test void calculatesWeeklyOccurrenceAndMonthlyLastDay(){Instant after=Instant.parse("2026-01-30T00:00:00Z");assertEquals(Instant.parse("2026-01-31T10:00:00Z"),calculator.next(request(ScheduleRecurrence.MONTHLY,LocalTime.of(10,0),null,null,31),after,ZoneId.of("UTC")));assertEquals(Instant.parse("2026-02-28T10:00:00Z"),calculator.next(request(ScheduleRecurrence.MONTHLY,LocalTime.of(10,0),null,null,31),Instant.parse("2026-01-31T10:00:00Z"),ZoneId.of("UTC")));assertEquals(Instant.parse("2026-02-02T10:00:00Z"),calculator.next(request(ScheduleRecurrence.WEEKLY,LocalTime.of(10,0),null,1,null),Instant.parse("2026-01-30T00:00:00Z"),ZoneId.of("UTC")));}
 @Test void daylightSavingGapMovesForwardDeterministically(){ScheduleRequest r=request(ScheduleRecurrence.DAILY,LocalTime.of(2,30),null,null,null);assertEquals(Instant.parse("2026-03-08T07:30:00Z"),calculator.next(r,Instant.parse("2026-03-07T08:00:00Z"),ZoneId.of("America/New_York")));}
}
