package com.runforge.backend.document;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record DocumentRequest(

        @NotBlank(message = "Document title is required")
        @Size(max = 150)
        String title,

        @NotBlank(message = "Document type is required")
        String documentType,

        @NotBlank(message = "Document template is required")
        String template,

        @Size(max = 3000)
        String description,

        String tone,

        @Size(max = 2000)
        String additionalInstructions,

        Map<String, String> details

) {}