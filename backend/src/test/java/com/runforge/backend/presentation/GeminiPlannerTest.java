package com.runforge.backend.presentation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GeminiPlannerTest {

    private static final String MODEL = "gemini-model-test";

    private JsonMapper mapper;
    private MockRestServiceServer server;
    private GeminiPlanner planner;

    @BeforeEach
    void setUp() {
        mapper = JsonMapper.builder().build();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        planner = new GeminiPlanner(
                mapper,
                new DeckValidator(),
                UUID.randomUUID().toString(),
                MODEL,
                builder.build()
        );
    }

    @Test
    void sendsNativeGeminiRequestAndParsesValidatedPlan() throws Exception {
        expectGeminiRequest()
                .andExpect(jsonPath("$.contents[0].parts[0].text").exists())
                .andExpect(jsonPath("$.generationConfig.responseMimeType")
                        .value("application/json"))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(32768))
                .andRespond(withSuccess(geminiResponse(validDeckJson(), "STOP"),
                        MediaType.APPLICATION_JSON));

        DeckSpec deck = planner.plan(
                "Test title", "EDUCATIONAL", 3, "Test instructions", DesignFamily.CORPORATE);

        assertEquals(3, deck.slides().size());
        assertEquals(DesignFamily.CORPORATE, deck.design());
        server.verify();
    }

    @Test
    void plansThreeSlidesWithStructuredNarrativeAndRequiredProgression() throws Exception {
        String planJson = mapper.writeValueAsString(Map.of(
                "storyArc", "Introduce AI, explain how it learns, then summarize its impact.",
                "design", Map.of("recommendedTemplate", "CORPORATE", "reason", "Clear and focused"),
                "slides", List.of(
                        Map.of("layout", "TITLE", "title", "Introduction to AI",
                                "purpose", "Establish the topic and audience context.",
                                "keyMessage", "AI learns patterns from information.",
                                "transitionFromPrevious", ""),
                        Map.of("layout", "BULLETS", "title", "How AI learns",
                                "purpose", "Explain the core learning process.",
                                "keyMessage", "Examples help models improve their predictions.",
                                "transitionFromPrevious", "With the topic established, explain its core mechanism.",
                                "bullets", List.of("Models process examples", "Patterns guide predictions")),
                        Map.of("layout", "CONCLUSION", "title", "Key takeaways",
                                "purpose", "Resolve the explanation with practical takeaways.",
                                "keyMessage", "AI outcomes depend on data and task design.",
                                "transitionFromPrevious", "The learning process explains both AI's value and limits.",
                                "bullets", List.of("Match AI to a clear task", "Review its outputs"))
                )));

        expectGeminiRequest()
                .andExpect(content().string(containsString("For exactly 3 slides")))
                .andExpect(content().string(containsString("transitionFromPrevious")))
                .andRespond(withSuccess(geminiResponse(planJson, "STOP"),
                        MediaType.APPLICATION_JSON));

        DeckSpec deck = planner.plan(
                "Introduction to AI", "EDUCATIONAL", 3, "For new learners", null);

        assertEquals(3, deck.slides().size());
        assertTrue(deck.storyArc().contains("Introduce AI"));
        assertEquals("Establish the topic and audience context.",
                deck.slides().get(0).purpose());
        assertTrue(deck.slides().get(1).keyMessage().contains("Examples help"));
        assertTrue(deck.slides().get(2).transitionFromPrevious().contains("learning process"));
        assertEquals(SlideLayout.TITLE, deck.slides().get(0).layout());
        assertEquals(SlideLayout.CONCLUSION, deck.slides().get(2).layout());
        server.verify();
    }

    @Test
    void acceptsLongStoryWithDistinctValidSlideStructuresInOnePlannerResponse() throws Exception {
        ObjectNode plan = (ObjectNode) PresentationTestFixtures.allLayoutsPlan(mapper);
        plan.put("storyArc", "Move from context through evidence and systems to practical conclusions.");
        for (JsonNode slide : plan.path("slides")) {
            ObjectNode structuredSlide = (ObjectNode) slide;
            structuredSlide.put("purpose", "Advance one distinct stage of the presentation.");
            structuredSlide.put("keyMessage", "This slide contributes a new point.");
        }
        String planJson = mapper.writeValueAsString(plan);

        expectGeminiRequest()
                .andRespond(withSuccess(geminiResponse(planJson, "STOP"),
                        MediaType.APPLICATION_JSON));

        DeckSpec deck = planner.plan(
                "A broad subject survey", "EDUCATIONAL", 12, "For a general audience", null);

        assertEquals(12, deck.slides().size());
        assertTrue(deck.storyArc().contains("context through evidence"));
        assertEquals(SlideLayout.TITLE, deck.slides().getFirst().layout());
        assertEquals(SlideLayout.CONCLUSION, deck.slides().getLast().layout());
        assertEquals(SlideLayout.values().length,
                deck.slides().stream().map(SlideSpec::layout).distinct().count());
        server.verify();
    }

    @Test
    void preservesDifferentTopicSpecificTimelineAndDiagramNarratives() throws Exception {
        String aiPlan = topicSpecificPlan(
                "Explain how AI systems learn", "A system learns from examples and applies patterns.",
                "DIAGRAM", Map.of(
                        "nodes", List.of(
                                Map.of("id", "data", "label", "Examples"),
                                Map.of("id", "model", "label", "Model"),
                                Map.of("id", "result", "label", "Prediction")),
                        "edges", List.of(
                                Map.of("from", "data", "to", "model", "label", "trains"),
                                Map.of("from", "model", "to", "result", "label", "produces"))));
        String historyPlan = topicSpecificPlan(
                "Trace the history of flight", "Flight advanced through engineering milestones.",
                "TIMELINE", Map.of("milestones", List.of(
                        Map.of("date", "Early experiments", "title", "Human flight attempts"),
                        Map.of("date", "1903", "title", "Powered flight"),
                        Map.of("date", "Today", "title", "Global air travel"))));

        expectGeminiRequest().andRespond(withSuccess(
                geminiResponse(aiPlan, "STOP"), MediaType.APPLICATION_JSON));
        expectGeminiRequest().andRespond(withSuccess(
                geminiResponse(historyPlan, "STOP"), MediaType.APPLICATION_JSON));

        DeckSpec ai = planner.plan(
                "How AI systems learn", "EDUCATIONAL", 3, "Explain simply", null);
        DeckSpec history = planner.plan(
                "History of flight", "EDUCATIONAL", 3, "For students", null);

        assertEquals(SlideLayout.DIAGRAM, ai.slides().get(1).layout());
        assertEquals(3, ai.slides().get(1).nodes().size());
        assertEquals(SlideLayout.TIMELINE, history.slides().get(1).layout());
        assertEquals(3, history.slides().get(1).milestones().size());
        assertNotEquals(ai.storyArc(), history.storyArc());
        server.verify();
    }

    @Test
    void permanent403IsSafeAndIsNotRetriedByPlanner() {
        expectGeminiRequest().andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"error":{"code":403,"message":"Permission denied"}}
                        """));

        GeminiApiException error = assertThrows(
                GeminiApiException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertEquals(403, error.statusCode());
        assertFalse(error.retryable());
        assertTrue(error.getMessage().contains("Permission denied"));
        server.verify();
    }

    @Test
    void rateLimitPreservesBoundedRetryAfterWithoutPlannerRetry() {
        expectGeminiRequest().andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", "4")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":429}}"));

        GeminiApiException error = assertThrows(
                GeminiApiException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertTrue(error.retryable());
        assertEquals(Duration.ofSeconds(4), error.retryAfter());
        server.verify();
    }

    @Test
    void serviceUnavailablePreservesOnlySanitizedProviderDiagnostics() {
        expectGeminiRequest().andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .header("x-goog-request-id", "request-test-503")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {
                          "error": {
                            "code": 503,
                            "status": "UNAVAILABLE",
                            "message": "Temporary provider capacity issue",
                            "details": [{"reason": "SERVICE_UNAVAILABLE"}],
                            "privatePayload": "must-not-be-retained"
                          }
                        }
                        """));

        GeminiApiException error = assertThrows(
                GeminiApiException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertEquals(503, error.statusCode());
        assertTrue(error.retryable());
        assertEquals("UNAVAILABLE", error.providerStatus());
        assertEquals("SERVICE_UNAVAILABLE", error.reason());
        assertEquals("Temporary provider capacity issue", error.diagnosticMessage());
        assertEquals("request-test-503", error.requestId());
        assertTrue(error.getMessage().contains("Temporary provider capacity issue"));
        assertFalse(error.getMessage().contains("privatePayload"));
        assertFalse(error.getMessage().contains("must-not-be-retained"));
        server.verify();
    }

    @Test
    void handlesEmptyCandidatesAsInvalidPlan() throws Exception {
        expectGeminiRequest().andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        expectGeminiRequest().andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        DeckValidationException error = assertThrows(
                DeckValidationException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertTrue(error.getMessage().contains("no response candidates"));
        server.verify();
    }

    @Test
    void detectsBlockedGeminiResponse() throws Exception {
        String blocked = mapper.writeValueAsString(Map.of(
                "promptFeedback", Map.of("blockReason", "SAFETY")));
        expectGeminiRequest().andRespond(withSuccess(blocked, MediaType.APPLICATION_JSON));
        expectGeminiRequest().andRespond(withSuccess(blocked, MediaType.APPLICATION_JSON));

        DeckValidationException error = assertThrows(
                DeckValidationException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertTrue(error.getMessage().contains("blocked"));
        server.verify();
    }

    @Test
    void detectsTruncatedResponse() throws Exception {
        String truncated = geminiResponse("{}", "MAX_TOKENS");
        expectGeminiRequest().andRespond(withSuccess(truncated, MediaType.APPLICATION_JSON));
        expectGeminiRequest().andRespond(withSuccess(truncated, MediaType.APPLICATION_JSON));

        DeckValidationException error = assertThrows(
                DeckValidationException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertTrue(error.getMessage().contains("truncated"));
        server.verify();
    }

    @Test
    void retriesMalformedJsonOnlyAsAPlanCorrection() throws Exception {
        String malformed = geminiResponse("{invalid}", "STOP");
        expectGeminiRequest().andRespond(withSuccess(malformed, MediaType.APPLICATION_JSON));
        expectGeminiRequest().andRespond(withSuccess(malformed, MediaType.APPLICATION_JSON));

        DeckValidationException error = assertThrows(
                DeckValidationException.class,
                () -> planner.plan("Test", "OTHER", 3, "", DesignFamily.CORPORATE));

        assertTrue(error.getMessage().contains("invalid JSON"));
        server.verify();
    }

    private ResponseActions expectGeminiRequest() {
        return server.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/"
                                + MODEL + ":generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    String configuredKey = request.getHeaders().getFirst("x-goog-api-key");
                    assertNotNull(configuredKey);
                    assertFalse(configuredKey.isBlank());
                    assertNull(request.getHeaders().getFirst("Authorization"));
                })
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    private String geminiResponse(String text, String finishReason) throws Exception {
        return mapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of(
                        "content", Map.of("parts", List.of(Map.of("text", text))),
                        "finishReason", finishReason))));
    }

    private String validDeckJson() throws Exception {
        return mapper.writeValueAsString(Map.of(
                "design", Map.of("recommendedTemplate", "CORPORATE"),
                "slides", List.of(
                        Map.of("layout", "TITLE", "title", "Test title", "subtitle", "Overview"),
                        Map.of("layout", "BULLETS", "title", "Key idea",
                                "bullets", List.of("Point one", "Point two")),
                        Map.of("layout", "CONCLUSION", "title", "Summary",
                                "bullets", List.of("Takeaway one"))
                )));
    }

    private String topicSpecificPlan(
            String topic,
            String storyArc,
            String middleLayout,
            Map<String, Object> layoutData
    ) throws Exception {
        Map<String, Object> middle = new java.util.HashMap<>(layoutData);
        middle.put("layout", middleLayout);
        middle.put("title", middleLayout.equals("DIAGRAM")
                ? "How the system works" : "Key flight milestones");
        middle.put("purpose", "Explain the topic using its natural structure.");
        middle.put("keyMessage", "The chosen structure makes this topic clearer.");
        middle.put("transitionFromPrevious", "Move from the introduction into the main explanation.");

        List<Map<String, Object>> slides = List.of(
                Map.of("layout", "TITLE", "title", topic,
                        "purpose", "Introduce the subject.",
                        "keyMessage", "The subject has a clear central idea.",
                        "transitionFromPrevious", ""),
                middle,
                Map.of("layout", "CONCLUSION", "title", "Key takeaways",
                        "purpose", "Summarize the main explanation.",
                        "keyMessage", "Remember the main relationship or progression.",
                        "transitionFromPrevious", "Use the main explanation to reach a conclusion.",
                        "bullets", List.of("Takeaway one", "Takeaway two")));
        return mapper.writeValueAsString(Map.of(
                "storyArc", storyArc,
                "design", Map.of("recommendedTemplate", "CORPORATE", "reason", "Test plan"),
                "slides", slides));
    }
}
