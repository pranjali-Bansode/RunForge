
package com.runforge.backend.presentation;

import com.runforge.backend.jobs.JobResponse;
import com.runforge.backend.jobs.JobService;
import com.runforge.backend.jobs.JobStatus;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@RestController
@RequestMapping("/api/presentations")
public class PresentationDownloadController {

    private final JobService jobService;

    @Value("${runforge.storage.presentations:generated/presentations}")
    private String storageDirectory;

    public PresentationDownloadController(JobService jobService) {
        this.jobService = jobService;
    }

    @GetMapping("/{jobId}/download")
    public ResponseEntity<Resource> downloadPresentation(
            @PathVariable UUID jobId
    ) {

        JobResponse job = jobService.getJob(jobId);

        if (!"GENERATE_PRESENTATION".equals(job.type())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "This job is not a presentation job"
            );
        }

        if (job.status() != JobStatus.COMPLETED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Presentation is not ready for download"
            );
        }

        Path filePath = Path.of(storageDirectory)
                .resolve(jobId + ".pptx");

        if (!Files.exists(filePath)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Generated presentation file not found"
            );
        }

        Resource resource = new FileSystemResource(filePath);

        String filename = "RunForge-Presentation-" + jobId + ".pptx";

        HttpHeaders headers = new HttpHeaders();

        headers.setContentType(
                MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                )
        );

        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename(filename)
                        .build()
        );

        return ResponseEntity.ok()
                .headers(headers)
                .body(resource);
    }
}
