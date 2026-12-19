package com.runforge.backend.schedules;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ScheduledTaskRunRepository extends JpaRepository<ScheduledTaskRunEntity,UUID> {
 Page<ScheduledTaskRunEntity> findBySchedule_IdOrderByScheduledOccurrenceDesc(UUID scheduleId,Pageable pageable);
 boolean existsBySchedule_IdAndScheduledOccurrence(UUID scheduleId,java.time.Instant occurrence);
}
