package com.runforge.backend.document;

import com.runforge.backend.jobs.JobRequest;
import com.runforge.backend.jobs.JobResponse;
import com.runforge.backend.jobs.JobService;
import com.runforge.backend.jobs.JobStatus;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/documents")
public class DocumentGenerationController {

    private final DocumentGenerationService documentGenerationService;
    private final JobService jobService;

    public DocumentGenerationController(
            DocumentGenerationService documentGenerationService,
            JobService jobService
    ) {
        this.documentGenerationService = documentGenerationService;
        this.jobService = jobService;
    }

    @PostMapping(
            value = "/generate",
            produces = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    )
    public ResponseEntity<byte[]> generateDocument(
            @Valid @RequestBody DocumentRequest request
    ) {

        Map<String, Object> payload = new HashMap<>();

        payload.put("title", request.title());
        payload.put("documentType", request.documentType());
        payload.put("description",
                request.description() == null ? "" : request.description());
        payload.put("tone",
                request.tone() == null ? "Professional" : request.tone());
        payload.put("details",
                request.details() == null ? Map.of() : request.details());

        JobResponse job = jobService.createJob(
                new JobRequest("GENERATE_DOCUMENT", payload)
        );

        try {
            jobService.updateStatus(job.id(), JobStatus.RUNNING);

            byte[] document =
                    documentGenerationService.generateDocument(request);

            jobService.updateStatus(job.id(), JobStatus.COMPLETED);

            String safeTitle = request.title()
                    .replaceAll("[^a-zA-Z0-9-_]", "_");

            return ResponseEntity.ok()
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + safeTitle + ".docx\""
                    )
                    .contentType(MediaType.parseMediaType(
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    ))
                    .contentLength(document.length)
                    .body(document);

        } catch (Exception ex) {
            jobService.updateStatus(job.id(), JobStatus.FAILED);
            throw ex;
        }
    }
}