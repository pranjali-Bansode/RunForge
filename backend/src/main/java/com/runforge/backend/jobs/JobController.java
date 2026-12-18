
package com.runforge.backend.jobs;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.Set;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @PostMapping("/ai-content")
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse createAiContentJob(@Valid @RequestBody AiContentRequest request) {
        Set<String> operations = Set.of("SUMMARIZATION", "KEY_POINT_EXTRACTION", "REWRITING", "EXPANSION", "CLASSIFICATION", "STRUCTURED_GENERATION");
        String operation = request.operation().toUpperCase();
        if (!operations.contains(operation)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a supported AI Content operation.");
        if (operation.equals("SUMMARIZATION") && (!oneOf(request.summaryLength(), "Short", "Medium", "Detailed") || !oneOf(request.outputFormat(), "Paragraph", "Bullet Points"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a valid summary length and output format.");
        if (operation.equals("REWRITING") && !oneOf(request.tone(), "Professional", "Formal", "Simple", "Friendly")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a valid rewriting tone.");
        if (operation.equals("EXPANSION") && (request.desiredLength() == null || request.desiredLength().isBlank())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Desired length is required for content expansion.");
        if (operation.equals("STRUCTURED_GENERATION") && !oneOf(request.outputFormat(), "JSON", "Markdown", "Plain Text")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose JSON, Markdown, or Plain Text.");
        LinkedHashMap<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", request.title()); payload.put("operation", operation); payload.put("inputText", request.inputText());
        payload.put("summaryLength", request.summaryLength()); payload.put("outputFormat", request.outputFormat()); payload.put("tone", request.tone());
        payload.put("desiredLength", request.desiredLength()); payload.put("categories", request.categories()); payload.put("structureInstructions", request.structureInstructions());
        return jobService.createJob(new JobRequest("AI_CONTENT", payload));
    }

    @PostMapping("/{id}/refine")
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse refineAiContent(@PathVariable UUID id, @Valid @RequestBody RefinementRequest request) {
        return jobService.createAiContentRefinement(id, request.instructions());
    }

    private boolean oneOf(String value, String... options) {
        return value != null && Set.of(options).contains(value);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse createJob(
            @Valid @RequestBody JobRequest request
    ) {
        return jobService.createJob(request);
    }

    @GetMapping("/{id}")
    public JobResponse getJob(@PathVariable UUID id) {
        return jobService.getJob(id);
    }

    @GetMapping
public java.util.List<JobResponse> getAllJobs() {
    return jobService.getAllJobs();
}

@DeleteMapping
@ResponseStatus(HttpStatus.NO_CONTENT)
public void clearAllJobs() {
    jobService.clearAllJobs();
}
    
@PatchMapping("/{id}/status")
public JobResponse updateStatus(
        @PathVariable UUID id,
        @RequestParam JobStatus status
) {
    return jobService.updateStatus(id, status);
}

}
