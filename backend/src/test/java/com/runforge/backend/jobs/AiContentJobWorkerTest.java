package com.runforge.backend.jobs;

import com.runforge.backend.aicontent.AiContentGenerationService;
import com.runforge.backend.presentation.GeminiApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiContentJobWorkerTest {
    @Mock JobRepository repository;
    @Mock JobService jobs;
    @Mock AiContentGenerationService generation;

    @Test void executesAllSixOperationsAndCompletesPersistableResults() {
        String[] operations = {"SUMMARIZATION", "KEY_POINT_EXTRACTION", "REWRITING", "EXPANSION", "CLASSIFICATION", "STRUCTURED_GENERATION"};
        for (String operation : operations) {
            UUID id = UUID.randomUUID();
            JobEntity job = new JobEntity(id, "AI_CONTENT", Map.of("title", "Test", "operation", operation, "inputText", "Input"), JobStatus.QUEUED, Instant.now());
            when(repository.findFirstByTypeAndStatusOrderByCreatedAtAsc("AI_CONTENT", JobStatus.QUEUED)).thenReturn(Optional.of(job));
            when(generation.generate(any())).thenReturn("Generated " + operation);

            new AiContentJobWorker(repository, jobs, generation, new JobProcessingGate()).processAiContentJobs();

            ArgumentCaptor<AiContentRequest> request = ArgumentCaptor.forClass(AiContentRequest.class);
            verify(generation).generate(request.capture());
            assertEquals(operation, request.getValue().operation());
            verify(jobs).updateStatus(id, JobStatus.RUNNING);
            verify(jobs).completeJob(id, "Generated " + operation);
            reset(repository, jobs, generation);
        }
    }

    @Test void recordsFailureWhenGenerationFails() {
        UUID id = UUID.randomUUID();
        JobEntity job = new JobEntity(id, "AI_CONTENT", Map.of("title", "Test", "operation", "SUMMARIZATION", "inputText", "Input"), JobStatus.QUEUED, Instant.now());
        when(repository.findFirstByTypeAndStatusOrderByCreatedAtAsc("AI_CONTENT", JobStatus.QUEUED)).thenReturn(Optional.of(job));
        doThrow(new IllegalStateException("Provider returned no content.")).when(generation).generate(any());
        when(jobs.getJob(id)).thenReturn(new JobResponse(id, "AI_CONTENT", job.getPayload(), JobStatus.RUNNING, job.getCreatedAt()));

        new AiContentJobWorker(repository, jobs, generation, new JobProcessingGate()).processAiContentJobs();

        verify(jobs).updateStatus(id, JobStatus.RUNNING);
        verify(jobs).failJob(id, "Provider returned no content.");
        verify(jobs, never()).completeJob(eq(id), anyString());
    }

    @Test void retriesTemporaryProviderFailureWithBoundedBackoff() {
        UUID id = UUID.randomUUID();
        JobEntity job = new JobEntity(id, "AI_CONTENT", Map.of("title", "Test", "operation", "SUMMARIZATION", "inputText", "Input"), JobStatus.QUEUED, Instant.now());
        when(repository.findFirstByTypeAndStatusOrderByCreatedAtAsc("AI_CONTENT", JobStatus.QUEUED)).thenReturn(Optional.of(job));
        doThrow(GeminiApiException.forStatus(503, null)).when(generation).generate(any());
        when(jobs.getJob(id)).thenReturn(new JobResponse(id, "AI_CONTENT", job.getPayload(), JobStatus.RUNNING, job.getCreatedAt()));
        List<Long> waits = new ArrayList<>();

        new AiContentJobWorker(repository, jobs, generation, new JobProcessingGate(), waits::add).processAiContentJobs();

        verify(generation, times(3)).generate(any());
        assertEquals(List.of(5000L, 10000L), waits);
        verify(jobs).failJob(eq(id), org.mockito.ArgumentMatchers.contains("503"));
    }
}
