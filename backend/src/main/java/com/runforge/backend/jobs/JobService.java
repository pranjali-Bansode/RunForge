
package com.runforge.backend.jobs;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.stream.Collectors;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.locks.Lock;

@Service
public class JobService {

    private final JobRepository jobRepository;
    private final JobProcessingGate processingGate;

    @Autowired
    public JobService(JobRepository jobRepository, JobProcessingGate processingGate) {
        this.jobRepository = jobRepository;
        this.processingGate = processingGate;
    }

    public JobService(JobRepository jobRepository) {
        this(jobRepository, new JobProcessingGate());
    }

    @Transactional
    public JobResponse createJob(JobRequest request) {
        Lock lock = processingGate.createLock();
        lock.lock();
        try {

        JobEntity entity = new JobEntity(
                UUID.randomUUID(),
                request.type(),
                request.payload(),
                JobStatus.QUEUED,
                Instant.now()
        );

        JobEntity savedJob = jobRepository.save(entity);

        return toResponse(savedJob);
        } finally {
            unlockAfterTransaction(lock);
        }
    }

    @Transactional
    public JobResponse createAiContentRefinement(UUID parentId, String instructions) {
        if (instructions == null || instructions.isBlank() || instructions.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a refinement instruction up to 2000 characters.");
        }
        Lock lock = processingGate.createLock();
        lock.lock();
        try {
            JobEntity parent = jobRepository.findById(parentId).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found: " + parentId));
            if (!"AI_CONTENT".equalsIgnoreCase(parent.getType())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only AI Content jobs can be refined.");
            }
            if (parent.getStatus() != JobStatus.COMPLETED || parent.getResult() == null || parent.getResult().isBlank()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Only completed AI Content jobs with a result can be refined.");
            }
            java.util.LinkedHashMap<String, Object> payload = new java.util.LinkedHashMap<>(parent.getPayload());
            payload.put("inputText", parent.getResult());
            payload.put("refinementInstructions", instructions.trim());
            payload.put("title", String.valueOf(payload.getOrDefault("title", "AI Content")) + " (Refined)");
            JobEntity refined = new JobEntity(UUID.randomUUID(), "AI_CONTENT", payload, JobStatus.QUEUED, Instant.now());
            refined.setParentJobId(parent.getId());
            return toResponse(jobRepository.save(refined));
        } finally {
            unlockAfterTransaction(lock);
        }
    }

    @Transactional(readOnly = true)
    public JobResponse getJob(UUID id) {

        JobEntity job = jobRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job not found: " + id
                        )
                );

        return toResponse(job);
    }

    @Transactional
    public JobResponse updateStatus(
            UUID id,
            JobStatus newStatus
    ) {

        JobEntity currentJob = jobRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job not found: " + id
                        )
                );

        boolean validTransition = switch (currentJob.getStatus()) {

            case QUEUED -> newStatus == JobStatus.RUNNING;

            case RUNNING ->
                    newStatus == JobStatus.COMPLETED
                    || newStatus == JobStatus.FAILED;

            case COMPLETED, FAILED -> false;
        };

        if (!validTransition) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid job status transition: "
                            + currentJob.getStatus()
                            + " -> " + newStatus
            );
        }

        currentJob.setStatus(newStatus);
        if (newStatus == JobStatus.RUNNING) currentJob.setStartedAt(Instant.now());
        if (newStatus == JobStatus.COMPLETED || newStatus == JobStatus.FAILED) currentJob.setCompletedAt(Instant.now());

        JobEntity updatedJob = jobRepository.save(currentJob);

        return toResponse(updatedJob);
    }

    @Transactional
    public JobResponse completeJob(UUID id, String result) {
        JobEntity job = jobRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found: " + id));
        if (job.getStatus() != JobStatus.RUNNING) throw new ResponseStatusException(HttpStatus.CONFLICT, "Only running jobs can be completed.");
        job.setResult(result);
        job.setFailureReason(null);
        job.setCompletedAt(Instant.now());
        job.setStatus(JobStatus.COMPLETED);
        return toResponse(jobRepository.save(job));
    }

    @Transactional
    public JobResponse failJob(UUID id, String reason) {
        JobEntity job = jobRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found: " + id));
        if (job.getStatus() != JobStatus.RUNNING) throw new ResponseStatusException(HttpStatus.CONFLICT, "Only running jobs can be failed.");
        job.setFailureReason(reason);
        job.setCompletedAt(Instant.now());
        job.setStatus(JobStatus.FAILED);
        return toResponse(jobRepository.save(job));
    }

@Transactional(readOnly = true)
public List<JobResponse> getAllJobs() {

    return jobRepository.findAllByOrderByCreatedAtDesc()
            .stream()
            .map(this::toResponse)
            .collect(Collectors.toList());
}

    @Transactional
    public void clearAllJobs() {
        Lock lock = processingGate.clearLock();
        lock.lock();
        try {
            jobRepository.deleteAllInBatch();
        } finally {
            unlockAfterTransaction(lock);
        }
    }

    private void unlockAfterTransaction(Lock lock) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    lock.unlock();
                }
            });
        } else {
            lock.unlock();
        }
    }

    private JobResponse toResponse(JobEntity job) {

        return new JobResponse(
                job.getId(),
                job.getType(),
                job.getPayload(),
                job.getStatus(),
                job.getCreatedAt(),
                job.getResult(),
                job.getFailureReason(),
                job.getStartedAt(),
                job.getCompletedAt(),
                job.getStartedAt() == null ? null : Math.max(0L, java.time.Duration.between(job.getStartedAt(), job.getCompletedAt() == null ? Instant.now() : job.getCompletedAt()).toMillis()),
                job.getParentJobId()
        );
    }
}
