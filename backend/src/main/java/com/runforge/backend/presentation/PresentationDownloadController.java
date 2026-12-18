
package com.runforge.backend.presentation;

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

    @Value("${runforge.storage.presentations:generated/presentations}")
    private String storageDirectory;

    public PresentationDownloadController() {}

    @GetMapping("/{jobId}/download")
    public ResponseEntity<Resource> downloadPresentation(
            @PathVariable UUID jobId
    ) {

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
