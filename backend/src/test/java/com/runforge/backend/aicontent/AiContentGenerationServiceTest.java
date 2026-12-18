package com.runforge.backend.aicontent;

import com.runforge.backend.jobs.AiContentRequest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class AiContentGenerationServiceTest {
    private final AiContentGenerationService service = new AiContentGenerationService(JsonMapper.builder().build(), "test-key", "test-model");

    @Test void buildsSummarizationPromptWithLengthAndFormat() {
        String prompt = service.buildPrompt(request("SUMMARIZATION", "Bullet Points", "Medium", null, null, null), "SUMMARIZATION");
        assertTrue(prompt.contains("Length: Medium")); assertTrue(prompt.contains("Format: Bullet Points"));
    }
    @Test void buildsKeyPointExtractionPrompt() {
        assertTrue(service.buildPrompt(request("KEY_POINT_EXTRACTION", null, null, null, null, null), "KEY_POINT_EXTRACTION").contains("structured bullet points"));
    }
    @Test void buildsRewritingPromptWithTone() {
        assertTrue(service.buildPrompt(request("REWRITING", null, null, "Friendly", null, null), "REWRITING").contains("Tone: Friendly"));
    }
    @Test void buildsExpansionPromptWithLength() {
        assertTrue(service.buildPrompt(request("EXPANSION", null, null, null, "800 words", null), "EXPANSION").contains("800 words"));
    }
    @Test void buildsClassificationPromptWithCategoriesAndExplanation() {
        String prompt = service.buildPrompt(request("CLASSIFICATION", null, null, null, null, "news, opinion"), "CLASSIFICATION");
        assertTrue(prompt.contains("news, opinion")); assertTrue(prompt.contains("brief explanation"));
    }
    @Test void buildsStructuredGenerationPromptWithFormatAndInstructions() {
        String prompt = service.buildPrompt(request("STRUCTURED_GENERATION", "JSON", null, null, null, null), "STRUCTURED_GENERATION");
        assertTrue(prompt.contains("Requested format: JSON"));
    }
    @Test void includesRefinementInstructionInGenerationPrompt() {
        AiContentRequest request = new AiContentRequest("Test", "REWRITING", "Prior output", null, null, "Formal", null, null, null, "Make it shorter");
        assertTrue(service.buildPrompt(request, "REWRITING").contains("Refinement instructions: Make it shorter"));
    }
    @Test void validatesJsonWhenRequested() {
        assertDoesNotThrow(() -> service.validateJsonOutput("{\"ok\":true}"));
        assertThrows(IllegalStateException.class, () -> service.validateJsonOutput("not json"));
    }

    private AiContentRequest request(String operation, String outputFormat, String summaryLength, String tone, String desiredLength, String categories) {
        return new AiContentRequest("Test task", operation, "Some supplied content", summaryLength, outputFormat, tone, desiredLength, categories, "Create useful output");
    }
}
