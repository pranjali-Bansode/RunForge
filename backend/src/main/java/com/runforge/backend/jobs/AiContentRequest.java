package com.runforge.backend.jobs;

import jakarta.validation.constraints.NotBlank;

public record AiContentRequest(
        @NotBlank String title,
        @NotBlank String operation,
        @NotBlank String inputText,
        String summaryLength,
        String outputFormat,
        String tone,
        String desiredLength,
        String categories,
        String structureInstructions,
        String refinementInstructions
) {
    public AiContentRequest(String title, String operation, String inputText, String summaryLength, String outputFormat,
            String tone, String desiredLength, String categories, String structureInstructions) {
        this(title, operation, inputText, summaryLength, outputFormat, tone, desiredLength, categories, structureInstructions, null);
    }
}
