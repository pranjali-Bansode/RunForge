package com.runforge.backend.jobs;

import com.runforge.backend.presentation.PresentationGenerationService;
import com.runforge.backend.presentation.GeminiApiException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.locks.Lock;

@Component
public class PresentationJobWorker {

    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 5000;
    private static final long MAX_RETRY_DELAY_MS = 60_000;

    @FunctionalInterface
    interface RetrySleeper {
        void sleep(long milliseconds) throws InterruptedException;
    }

    private final JobRepository jobRepository;
    private final JobService jobService;
    private final PresentationGenerationService presentationService;
    private final JsonMapper mapper;
    private final RetrySleeper retrySleeper;
    private final JobProcessingGate processingGate;

    @Value("${runforge.storage.presentations:generated/presentations}")
    private String storageDirectory;

    @Autowired
    public PresentationJobWorker(
            JobRepository jobRepository,
            JobService jobService,
            PresentationGenerationService presentationService,
            JsonMapper mapper,
            JobProcessingGate processingGate
    ) {
        this(jobRepository, jobService, presentationService, mapper, Thread::sleep, processingGate);
    }

    PresentationJobWorker(
            JobRepository jobRepository,
            JobService jobService,
            PresentationGenerationService presentationService,
            JsonMapper mapper,
            RetrySleeper retrySleeper,
            JobProcessingGate processingGate
    ) {
        this.jobRepository = jobRepository;
        this.jobService = jobService;
        this.presentationService = presentationService;
        this.mapper = mapper;
        this.retrySleeper = retrySleeper;
        this.processingGate = processingGate;
    }

    PresentationJobWorker(
            JobRepository jobRepository,
            JobService jobService,
            PresentationGenerationService presentationService,
            JsonMapper mapper,
            RetrySleeper retrySleeper
    ) {
        this(jobRepository, jobService, presentationService, mapper, retrySleeper, new JobProcessingGate());
    }

    @Scheduled(fixedDelay = 5000)
    public void processPresentationJobs() {
        Lock lock = processingGate.workerLock();
        lock.lock();
        try {
            processNextPresentationJob();
        } finally {
            lock.unlock();
        }
    }

    private void processNextPresentationJob() {

        var optionalJob =
                jobRepository.findFirstByTypeAndStatusOrderByCreatedAtAsc(
                        "GENERATE_PRESENTATION",
                        JobStatus.QUEUED
                );

        if (optionalJob.isEmpty()) {
            return;
        }

        JobEntity job = optionalJob.get();

        try {
            jobService.updateStatus(job.getId(), JobStatus.RUNNING);

            var payload = mapper.valueToTree(job.getPayload());

            byte[] pptxBytes = null;

            // Provider retry policy: at most three total attempts. Retry Gemini
            // 408/429/5xx and connection/timeouts only; never retry permanent
            // 4xx responses. Gemini 429 Retry-After is honored up to 60 seconds.
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {

                try {
                    System.out.println(
                            "Presentation generation attempt "
                                    + attempt + "/" + MAX_ATTEMPTS
                                    + " for job: " + job.getId()
                    );

                    pptxBytes =
                            presentationService.generatePresentation(payload);

                    break;

                } catch (Exception exception) {

                    System.err.println(
                            "Presentation attempt " + attempt
                                    + " failed: " + exception.getMessage()
                    );

                    boolean retryable = exception instanceof GeminiApiException geminiError
                            ? geminiError.retryable()
                            : exception instanceof ResourceAccessException;

                    if (!retryable) {
                        throw exception;
                    }

                    if (attempt == MAX_ATTEMPTS) {
                        throw exception;
                    }

                    try {
                        retrySleeper.sleep(retryDelay(exception, attempt));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw interrupted;
                    }
                }
            }

            if (pptxBytes == null) {
                throw new IllegalStateException(
                        "Presentation generation returned no file."
                );
            }

            Path directory = Path.of(storageDirectory);
            Files.createDirectories(directory);

            Path filePath = directory.resolve(job.getId() + ".pptx");

            Files.write(filePath, pptxBytes);

            jobService.updateStatus(job.getId(), JobStatus.COMPLETED);

            System.out.println(
                    "Presentation generated successfully: " + filePath
            );

        } catch (Exception exception) {

            System.err.println(
                    "Presentation job failed: "
                            + job.getId() + " - " + exception.getMessage()
            );

            try {
                if (jobService.getJob(job.getId()).status()
                        == JobStatus.RUNNING) {

                    jobService.updateStatus(
                            job.getId(),
                            JobStatus.FAILED
                    );
                }
            } catch (Exception statusException) {
                System.err.println(
                        "Could not update presentation job status: "
                                + statusException.getMessage()
                );
            }
        }
    }

    private long retryDelay(Exception exception, int failedAttempt) {
        if (exception instanceof GeminiApiException geminiError
                && geminiError.retryAfter() != null) {
            return Math.min(geminiError.retryAfter().toMillis(), MAX_RETRY_DELAY_MS);
        }
        long exponentialDelay = RETRY_DELAY_MS * (1L << (failedAttempt - 1));
        return Math.min(exponentialDelay, MAX_RETRY_DELAY_MS);
    }
}
