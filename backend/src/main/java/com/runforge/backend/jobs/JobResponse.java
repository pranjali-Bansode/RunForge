
package com.runforge.backend.jobs;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record JobResponse(
        UUID id,
        String type,
        Map<String, Object> payload,
        JobStatus status,
        Instant createdAt,
        String result,
        String failureReason,
        Instant startedAt,
        Instant completedAt,
        Long executionDurationMs,
        UUID parentJobId
) {
    public JobResponse(UUID id, String type, Map<String, Object> payload, JobStatus status, Instant createdAt) {
        this(id, type, payload, status, createdAt, null, null, null, null, null, null);
    }
}
