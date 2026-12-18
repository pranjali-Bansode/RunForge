package com.runforge.backend.jobs;

import com.runforge.backend.aicontent.AiContentGenerationService;
import com.runforge.backend.presentation.GeminiApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

import java.util.concurrent.locks.Lock;

@Component
public class AiContentJobWorker {
    private static final int MAX_ATTEMPTS = 3;

    @FunctionalInterface
    interface RetrySleeper { void sleep(long milliseconds) throws InterruptedException; }

    private final JobRepository repository;
    private final JobService jobs;
    private final AiContentGenerationService generation;
    private final JobProcessingGate gate;
    private final RetrySleeper retrySleeper;

    @Autowired
    public AiContentJobWorker(JobRepository repository, JobService jobs, AiContentGenerationService generation, JobProcessingGate gate) {
        this(repository, jobs, generation, gate, Thread::sleep);
    }

    AiContentJobWorker(JobRepository repository, JobService jobs, AiContentGenerationService generation, JobProcessingGate gate, RetrySleeper retrySleeper) {
        this.repository = repository; this.jobs = jobs; this.generation = generation; this.gate = gate;
        this.retrySleeper = retrySleeper;
    }

    @Scheduled(fixedDelay = 5000)
    public void processAiContentJobs() {
        Lock lock = gate.workerLock(); lock.lock();
        try { repository.findFirstByTypeAndStatusOrderByCreatedAtAsc("AI_CONTENT", JobStatus.QUEUED).ifPresent(this::process); }
        finally { lock.unlock(); }
    }

    private void process(JobEntity job) {
        try {
            jobs.updateStatus(job.getId(), JobStatus.RUNNING);
            AiContentRequest request = new AiContentRequest(
                    text(job, "title"), text(job, "operation"), text(job, "inputText"),
                    text(job, "summaryLength"), text(job, "outputFormat"), text(job, "tone"),
                    text(job, "desiredLength"), text(job, "categories"), text(job, "structureInstructions"),
                    text(job, "refinementInstructions"));
            String result = null;
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                try { result = generation.generate(request); break; }
                catch (Exception e) {
                    boolean retryable = e instanceof GeminiApiException ge ? ge.retryable() : e instanceof ResourceAccessException;
                    if (!retryable || attempt == MAX_ATTEMPTS) throw e;
                    try {
                        long delay = e instanceof GeminiApiException ge && ge.retryAfter() != null
                                ? Math.min(ge.retryAfter().toMillis(), 60_000) : 5000L * (1L << (attempt - 1));
                        retrySleeper.sleep(delay);
                    } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw interrupted; }
                }
            }
            jobs.completeJob(job.getId(), result);
        } catch (Exception e) {
            String message = e.getMessage();
            if (message == null || message.isBlank()) message = "AI Content generation failed.";
            try { if (jobs.getJob(job.getId()).status() == JobStatus.RUNNING) jobs.failJob(job.getId(), message.substring(0, Math.min(1000, message.length()))); }
            catch (Exception ignored) { }
        }
    }
    private String text(JobEntity job, String key) { Object value = job.getPayload().get(key); return value == null ? "" : value.toString(); }
}
