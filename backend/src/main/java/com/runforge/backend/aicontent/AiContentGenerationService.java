package com.runforge.backend.aicontent;

import com.runforge.backend.jobs.AiContentRequest;
import com.runforge.backend.presentation.GeminiApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

@Service
public class AiContentGenerationService {
    private final JsonMapper mapper;
    private final RestClient client = RestClient.create();
    private final String apiKey;
    private final String model;

    public AiContentGenerationService(JsonMapper mapper,
            @Value("${gemini.api.key}") String apiKey,
            @Value("${gemini.api.model}") String model) {
        this.mapper = mapper;
        this.apiKey = apiKey;
        this.model = model;
    }

    public String generate(AiContentRequest request) {
        String operation = request.operation().toUpperCase();
        if (!List.of("SUMMARIZATION", "KEY_POINT_EXTRACTION", "REWRITING", "EXPANSION", "CLASSIFICATION", "STRUCTURED_GENERATION").contains(operation)) {
            throw new IllegalArgumentException("Choose a supported AI Content operation.");
        }
        String prompt = buildPrompt(request, operation);
        Map<String, Object> generationConfig = "JSON".equalsIgnoreCase(request.outputFormat())
                ? Map.of("responseMimeType", "application/json", "maxOutputTokens", 8192)
                : Map.of("maxOutputTokens", 8192);
        JsonNode response;
        try {
            response = client.post()
                    .uri("https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .body(Map.of("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))), "generationConfig", generationConfig))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw GeminiApiException.from(e);
        }
        JsonNode candidates = response == null ? null : response.path("candidates");
        if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
            throw new IllegalStateException("Gemini did not return generated content.");
        }
        String result = candidates.get(0).path("content").path("parts").get(0).path("text").asText("").trim();
        if (result.isBlank()) throw new IllegalStateException("Gemini returned empty content.");
        if (operation.equals("STRUCTURED_GENERATION") && "JSON".equalsIgnoreCase(request.outputFormat())) {
            validateJsonOutput(result);
        }
        return result;
    }

    String buildPrompt(AiContentRequest r, String operation) {
        String rules = switch (operation) {
            case "SUMMARIZATION" -> "Summarize the input. Length: " + value(r.summaryLength(), "Medium") + ". Format: " + value(r.outputFormat(), "Paragraph") + ".";
            case "KEY_POINT_EXTRACTION" -> "Extract the important information as clear, structured bullet points.";
            case "REWRITING" -> "Rewrite to improve clarity, grammar, and readability. Tone: " + value(r.tone(), "Professional") + ". Preserve the original meaning.";
            case "EXPANSION" -> "Expand the input into detailed, meaningful content of approximately " + value(r.desiredLength(), "500 words") + ". Do not add unsupported facts.";
            case "CLASSIFICATION" -> "Classify the text. Use these user categories when provided: " + value(r.categories(), "Choose from these suitable categories: business, education, technology, health, science, entertainment, sports, politics, or other") + ". Return the predicted category and a brief explanation.";
            default -> "Generate structured content. Requested format: " + value(r.outputFormat(), "Markdown") + ". Follow these instructions: " + value(r.structureInstructions(), "Use a clear and useful structure") + ".";
        };
        String refinement = r.refinementInstructions() == null || r.refinementInstructions().isBlank()
                ? "" : "\n\nRefinement instructions: " + r.refinementInstructions();
        return "You are RunForge's AI Content task processor. Complete the requested operation as a single task. Do not converse with the user.\n"
                + rules + refinement + "\n\nTask: " + r.title() + "\n\nInput:\n" + r.inputText();
    }
    void validateJsonOutput(String result) {
        try { mapper.readTree(result); }
        catch (Exception e) { throw new IllegalStateException("Generated content was not valid JSON. Please retry."); }
    }
    private String value(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
}
