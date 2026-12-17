package com.runforge.backend.jobs;

import com.runforge.backend.presentation.GeminiApiException;
import com.runforge.backend.presentation.PresentationGenerationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PresentationJobWorkerRetryTest {

    @Mock
    private JobRepository jobRepository;
    @Mock
    private JobService jobService;
    @Mock
    private PresentationGenerationService presentationService;

    private JobEntity queuedJob;
    private UUID jobId;

    @BeforeEach
    void setUp() {
        jobId = UUID.randomUUID();
        queuedJob = new JobEntity(
                jobId,
                "GENERATE_PRESENTATION",
                Map.of("title", "Retry test"),
                JobStatus.QUEUED,
                Instant.now());
        when(jobRepository.findFirstByTypeAndStatusOrderByCreatedAtAsc(
                "GENERATE_PRESENTATION", JobStatus.QUEUED))
                .thenReturn(Optional.of(queuedJob));
        when(jobService.getJob(jobId)).thenReturn(new JobResponse(
                jobId, queuedJob.getType(), queuedJob.getPayload(), JobStatus.RUNNING,
                queuedJob.getCreatedAt()));
    }

    @Test
    void permanent403FailsJobWithoutRetry() {
        doThrow(GeminiApiException.forStatus(403, null))
                .when(presentationService).generatePresentation(any());
        List<Long> waits = new ArrayList<>();

        worker(waits).processPresentationJobs();

        verify(presentationService, times(1)).generatePresentation(any());
        assertEquals(List.of(), waits);
        verify(jobService).updateStatus(jobId, JobStatus.FAILED);
    }

    @Test
    void rateLimitUsesRetryAfterAndStopsAfterThreeAttempts() {
        doThrow(GeminiApiException.forStatus(429, Duration.ofSeconds(7)))
                .when(presentationService).generatePresentation(any());
        List<Long> waits = new ArrayList<>();

        worker(waits).processPresentationJobs();

        verify(presentationService, times(3)).generatePresentation(any());
        assertEquals(List.of(7000L, 7000L), waits);
        verify(jobService).updateStatus(jobId, JobStatus.FAILED);
    }

    @Test
    void serverErrorsUseBoundedExponentialRetry() {
        doThrow(GeminiApiException.forStatus(503, null))
                .when(presentationService).generatePresentation(any());
        List<Long> waits = new ArrayList<>();

        worker(waits).processPresentationJobs();

        verify(presentationService, times(3)).generatePresentation(any());
        assertEquals(List.of(5000L, 10000L), waits);
    }

    @Test
    void connectionAndTimeoutFailuresAreRetried() {
        doThrow(new ResourceAccessException("test transport timeout"))
                .when(presentationService).generatePresentation(any());
        List<Long> waits = new ArrayList<>();

        worker(waits).processPresentationJobs();

        verify(presentationService, times(3)).generatePresentation(any());
        assertEquals(List.of(5000L, 10000L), waits);
    }

    @Test
    void permanent400FailsJobWithoutRetry() {
        doThrow(GeminiApiException.forStatus(400, null))
                .when(presentationService).generatePresentation(any());
        List<Long> waits = new ArrayList<>();

        worker(waits).processPresentationJobs();

        verify(presentationService, times(1)).generatePresentation(any());
        assertEquals(List.of(), waits);
    }

    private PresentationJobWorker worker(List<Long> waits) {
        return new PresentationJobWorker(
                jobRepository,
                jobService,
                presentationService,
                JsonMapper.builder().build(),
                waits::add);
    }
}
