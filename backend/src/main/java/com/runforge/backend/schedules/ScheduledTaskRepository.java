package com.runforge.backend.schedules;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface ScheduledTaskRepository extends JpaRepository<ScheduledTaskEntity,UUID> {
 List<ScheduledTaskEntity> findAllByOrderByCreatedAtDesc();
 @Query(value="select id from scheduled_tasks where status='ACTIVE' and next_run_at <= :now order by next_run_at for update skip locked",nativeQuery=true)
 List<UUID> lockDueIds(@Param("now") java.time.Instant now);
}
