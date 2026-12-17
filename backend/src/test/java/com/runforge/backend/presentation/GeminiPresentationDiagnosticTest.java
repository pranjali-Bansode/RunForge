package com.runforge.backend.presentation;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Manually enabled, one-remote-request diagnostic for the presentation planner.
 * It is skipped unless explicitly enabled with the approval system property.
 */
class GeminiPresentationDiagnosticTest {

    private static final String MODEL = "gemini-3.5-flash-lite";
    private static final String ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/"
                    + MODEL + ":generateContent";
    private static final String TITLE = "The Future of Artificial Intelligence";
    private static final String DIAGNOSTIC_PROMPT = """
            Create exactly 3 slides for the presentation titled "%s".
            Use these slide titles and topics in this exact order:
            1. Introduction to AI
            2. Real-world applications
            3. Future of AI
            Return only one JSON object in this schema:
            {"design":{"recommendedTemplate":"CORPORATE","reason":"..."},
             "slides":[
              {"layout":"TITLE","title":"Introduction to AI","subtitle":"..."},
              {"layout":"BULLETS","title":"Real-world applications","bullets":["...","..."]},
              {"layout":"CONCLUSION","title":"Future of AI","bullets":["...","..."]}
             ]}
            Keep each slide concise and do not add or omit slides.
            """.formatted(TITLE);

    @Test
    void oneRequestUsesSimplifiedPromptAndValidatesThreeSlides() throws Exception {
        assumeTrue(Boolean.getBoolean("runforge.gemini.live-diagnostic.approved"),
                "Live diagnostic requires explicit approval via the system property.");

        String apiKey = System.getenv("GEMINI_API_KEY");
        assumeTrue(apiKey != null && !apiKey.isBlank(),
                "GEMINI_API_KEY must be configured in the process environment.");

        JsonMapper mapper = JsonMapper.builder().build();
        OneRemoteCallInterceptor interceptor = new OneRemoteCallInterceptor(mapper);
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(120));

        RestClient client = RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(interceptor)
                .build();
        GeminiPlanner planner = new GeminiPlanner(
                mapper,
                new DeckValidator(),
                apiKey,
                MODEL,
                client
        );

        DeckSpec deck;
        try {
            deck = planner.plan(
                    TITLE,
                    "EDUCATIONAL",
                    3,
                    "Slide 1: Introduction to AI. Slide 2: Real-world applications. "
                            + "Slide 3: Future of AI.",
                    DesignFamily.CORPORATE
            );
        } catch (GeminiApiException error) {
            // GeminiApiException exposes only its sanitized, allowlisted diagnostics.
            throw new AssertionError(
                    "Gemini presentation diagnostic failed: " + error.getMessage());
        }

        assertEquals(1, interceptor.remoteCallCount(),
                "The diagnostic must make no more than one real HTTP request.");
        assertEquals(3, deck.slides().size());
        assertEquals("Introduction to AI", deck.slides().get(0).title());
        assertEquals("Real-world applications", deck.slides().get(1).title());
        assertEquals("Future of AI", deck.slides().get(2).title());
        assertEquals(SlideLayout.TITLE, deck.slides().get(0).layout());
        assertEquals(SlideLayout.CONCLUSION, deck.slides().get(2).layout());
    }

    /** Rewrites planner-only prompt/token fields and replays later planner attempts locally. */
    private static final class OneRemoteCallInterceptor
            implements ClientHttpRequestInterceptor {

        private final JsonMapper mapper;
        private final AtomicInteger remoteCalls = new AtomicInteger();
        private CachedResponse firstResponse;

        private OneRemoteCallInterceptor(JsonMapper mapper) {
            this.mapper = mapper;
        }

        @Override
        public ClientHttpResponse intercept(
                HttpRequest request,
                byte[] body,
                ClientHttpRequestExecution execution
        ) throws IOException {
            assertEquals(ENDPOINT, request.getURI().toString());
            assertNotNull(request.getHeaders().getFirst("x-goog-api-key"));
            assertNull(request.getHeaders().getFirst("Authorization"));

            JsonNode json = mapper.readTree(body);
            assertTrue(json.path("contents").isArray());
            assertTrue(json.path("contents").get(0).path("parts").isArray());
            assertEquals("application/json",
                    json.path("generationConfig").path("responseMimeType").asText());

            ObjectNode requestJson = (ObjectNode) json;
            ((ObjectNode) requestJson.path("contents").get(0)
                    .path("parts").get(0)).put("text", DIAGNOSTIC_PROMPT);
            ((ObjectNode) requestJson.path("generationConfig")).put("maxOutputTokens", 4096);
            byte[] diagnosticBody = mapper.writeValueAsBytes(requestJson);

            if (firstResponse != null) {
                return firstResponse.toResponse();
            }

            // This is the only branch that reaches the network. Keep the response for
            // planner validation feedback attempts so they cannot trigger another call.
            remoteCalls.incrementAndGet();
            ClientHttpResponse response = execution.execute(request, diagnosticBody);
            try (response) {
                firstResponse = new CachedResponse(
                        response.getStatusCode(),
                        response.getStatusText(),
                        response.getHeaders(),
                        response.getBody().readAllBytes()
                );
            }
            return firstResponse.toResponse();
        }

        private int remoteCallCount() {
            return remoteCalls.get();
        }
    }

    private record CachedResponse(
            HttpStatusCode status,
            String statusText,
            HttpHeaders headers,
            byte[] body
    ) {
        private CachedResponse {
            HttpHeaders copy = new HttpHeaders();
            copy.putAll(headers);
            headers = HttpHeaders.readOnlyHttpHeaders(copy);
            body = body.clone();
        }

        private ClientHttpResponse toResponse() {
            return new ClientHttpResponse() {
                @Override
                public HttpStatusCode getStatusCode() {
                    return status;
                }

                @Override
                public String getStatusText() {
                    return statusText;
                }

                @Override
                public HttpHeaders getHeaders() {
                    return headers;
                }

                @Override
                public ByteArrayInputStream getBody() {
                    return new ByteArrayInputStream(body);
                }

                @Override
                public void close() {
                    // In-memory response has no external resources.
                }
            };
        }
    }
}
