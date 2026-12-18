package com.runforge.backend.jobs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    @Mock
    private JobRepository jobRepository;

    @org.mockito.Spy
    private JobProcessingGate processingGate = new JobProcessingGate();

    @InjectMocks
    private JobService jobService;

    @Test
    void shouldCreateJobWithQueuedStatus() {
        JobRequest request = new JobRequest(
                "SEND_EMAIL",
                Map.of("recipient", "demo@example.com")
        );

        when(jobRepository.save(any(JobEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        JobResponse job = jobService.createJob(request);

        assertNotNull(job.id());
        assertEquals("SEND_EMAIL", job.type());
        assertEquals(JobStatus.QUEUED, job.status());
        assertEquals("demo@example.com", job.payload().get("recipient"));
        assertNotNull(job.createdAt());

        verify(jobRepository).save(any(JobEntity.class));
    }

    @Test
    void shouldRetrieveExistingJob() {
        UUID id = UUID.randomUUID();

        JobEntity entity = new JobEntity(
                id,
                "SEND_EMAIL",
                Map.of("recipient", "demo@example.com"),
                JobStatus.QUEUED,
                Instant.now()
        );

        when(jobRepository.findById(id)).thenReturn(Optional.of(entity));

        JobResponse retrieved = jobService.getJob(id);

        assertEquals(id, retrieved.id());
        assertEquals("SEND_EMAIL", retrieved.type());
        assertEquals(JobStatus.QUEUED, retrieved.status());
    }

    @Test
    void shouldUpdateJobStatus() {
        UUID id = UUID.randomUUID();

        JobEntity entity = new JobEntity(
                id,
                "SEND_EMAIL",
                Map.of("recipient", "demo@example.com"),
                JobStatus.QUEUED,
                Instant.now()
        );

        when(jobRepository.findById(id)).thenReturn(Optional.of(entity));
        when(jobRepository.save(any(JobEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        JobResponse updated = jobService.updateStatus(id, JobStatus.RUNNING);

        assertEquals(JobStatus.RUNNING, updated.status());
        verify(jobRepository).save(entity);
    }

    @Test
    void shouldThrowNotFoundForUnknownJob() {
        UUID unknownId = UUID.randomUUID();

        when(jobRepository.findById(unknownId)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> jobService.getJob(unknownId)
        );

        assertEquals(404, exception.getStatusCode().value());
    }

    @Test
    void shouldRejectInvalidStatusTransition() {
        UUID id = UUID.randomUUID();

        JobEntity entity = new JobEntity(
                id,
                "SEND_EMAIL",
                Map.of("recipient", "demo@example.com"),
                JobStatus.QUEUED,
                Instant.now()
        );

        when(jobRepository.findById(id)).thenReturn(Optional.of(entity));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> jobService.updateStatus(id, JobStatus.COMPLETED)
        );

        assertEquals(409, exception.getStatusCode().value());
        verify(jobRepository, never()).save(any(JobEntity.class));
    }

    @Test
    void shouldCreateRefinementAsQueuedChildWithoutChangingParentResult() {
        UUID parentId = UUID.randomUUID();
        Map<String, Object> parentPayload = Map.of("title", "Original", "operation", "REWRITING", "inputText", "Source", "tone", "Friendly");
        JobEntity parent = new JobEntity(parentId, "AI_CONTENT", parentPayload, JobStatus.COMPLETED, Instant.now());
        parent.setResult("Original generated result");
        when(jobRepository.findById(parentId)).thenReturn(Optional.of(parent));
        when(jobRepository.save(any(JobEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        JobResponse refined = jobService.createAiContentRefinement(parentId, "  Make it concise.  ");

        assertEquals(JobStatus.QUEUED, refined.status());
        assertEquals(parentId, refined.parentJobId());
        assertEquals("Original generated result", refined.payload().get("inputText"));
        assertEquals("Make it concise.", refined.payload().get("refinementInstructions"));
        assertEquals("REWRITING", refined.payload().get("operation"));
        assertEquals("Original generated result", parent.getResult());
        verify(jobRepository).save(argThat(child -> child.getId().equals(refined.id())
                && parentId.equals(child.getParentJobId())
                && child.getStatus() == JobStatus.QUEUED));
    }

    @Test
    void shouldRejectRefinementForInvalidInstructionsAndUnfinishedOrNonAiJobs() {
        UUID id = UUID.randomUUID();
        JobEntity queued = new JobEntity(id, "AI_CONTENT", Map.of("title", "Queued"), JobStatus.QUEUED, Instant.now());
        when(jobRepository.findById(id)).thenReturn(Optional.of(queued));

        ResponseStatusException invalidInstructions = assertThrows(ResponseStatusException.class,
                () -> jobService.createAiContentRefinement(id, "  "));
        assertEquals(400, invalidInstructions.getStatusCode().value());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> jobService.createAiContentRefinement(id, "Improve this"));

        assertEquals(409, exception.getStatusCode().value());

        UUID nonAiId = UUID.randomUUID();
        when(jobRepository.findById(nonAiId)).thenReturn(Optional.of(new JobEntity(
                nonAiId, "SEND_EMAIL", Map.of("subject", "Existing"), JobStatus.COMPLETED, Instant.now())));
        ResponseStatusException nonAiException = assertThrows(ResponseStatusException.class,
                () -> jobService.createAiContentRefinement(nonAiId, "Improve this"));
        assertEquals(400, nonAiException.getStatusCode().value());
        verify(jobRepository, never()).save(any(JobEntity.class));
    }

    @Test
    void shouldKeepARefinementChainNavigableAcrossGenerations() {
        UUID rootId = UUID.randomUUID();
        JobEntity root = new JobEntity(rootId, "AI_CONTENT", Map.of("title", "Root", "operation", "SUMMARIZATION", "inputText", "Source"), JobStatus.COMPLETED, Instant.now());
        root.setResult("First output");
        when(jobRepository.findById(rootId)).thenReturn(Optional.of(root));
        when(jobRepository.save(any(JobEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        JobResponse first = jobService.createAiContentRefinement(rootId, "Refine once");

        JobEntity firstEntity = new JobEntity(first.id(), first.type(), first.payload(), JobStatus.COMPLETED, first.createdAt());
        firstEntity.setResult("Second input");
        when(jobRepository.findById(first.id())).thenReturn(Optional.of(firstEntity));
        JobResponse second = jobService.createAiContentRefinement(first.id(), "Refine again");

        assertEquals(first.id(), second.parentJobId());
        assertEquals("Second input", second.payload().get("inputText"));
        assertEquals("Second input", firstEntity.getResult());
    }
}
