package com.runforge.backend.presentation;

import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/** Safe provider failure metadata used by the async worker's retry policy. */
public final class GeminiApiException extends RuntimeException {

    private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(60);
    private static final int MAX_ERROR_BODY_CHARS = 16_384;
    private static final int MAX_DIAGNOSTIC_CHARS = 320;
    private static final JsonMapper ERROR_MAPPER = JsonMapper.builder().build();
    private static final Pattern API_KEY = Pattern.compile(
            "(?i)(?:AIza[0-9a-z_-]{20,}|AQ\\.[0-9a-z._-]{12,})");
    private static final Pattern BEARER_TOKEN = Pattern.compile(
            "(?i)(Bearer\\s+)[A-Za-z0-9._~+/-]+=*");
    private static final Pattern CREDENTIAL_ASSIGNMENT = Pattern.compile(
            "(?i)\\b(api[_-]?key|access[_-]?token|authorization|secret|password)"
                    + "\\b\\s*[:=]\\s*[\\\"']?[^\\s,;\\\"'}]+");
    private static final Pattern QUERY_KEY = Pattern.compile(
            "(?i)([?&]key=)[^&\\s]+");

    private final int statusCode;
    private final boolean retryable;
    private final Duration retryAfter;
    private final String providerStatus;
    private final String reason;
    private final String diagnosticMessage;
    private final String requestId;

    private GeminiApiException(
            int statusCode,
            Duration retryAfter,
            String providerStatus,
            String reason,
            String diagnosticMessage,
            String requestId
    ) {
        super(formatMessage(statusCode, providerStatus, reason, diagnosticMessage, requestId));
        this.statusCode = statusCode;
        this.retryable = statusCode == 408 || statusCode == 429 || statusCode >= 500;
        this.retryAfter = retryAfter;
        this.providerStatus = providerStatus;
        this.reason = reason;
        this.diagnosticMessage = diagnosticMessage;
        this.requestId = requestId;
    }

    public static GeminiApiException from(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        Duration retryAfter = status == 429
                ? parseRetryAfter(exception.getResponseHeaders())
                : null;
        JsonNode error = parseError(exception.getResponseBodyAsString());
        String providerStatus = safeIdentifier(error.path("status").asText(""));
        String reason = extractReason(error);
        String message = sanitize(error.path("message").asText(""), MAX_DIAGNOSTIC_CHARS);
        String requestId = extractRequestId(exception.getResponseHeaders(), error);
        return new GeminiApiException(
                status, retryAfter, providerStatus, reason, message, requestId);
    }

    public static GeminiApiException forStatus(int statusCode, Duration retryAfter) {
        return new GeminiApiException(statusCode, bounded(retryAfter), "", "", "", "");
    }

    public int statusCode() {
        return statusCode;
    }

    public boolean retryable() {
        return retryable;
    }

    public Duration retryAfter() {
        return retryAfter;
    }

    public String providerStatus() {
        return providerStatus;
    }

    public String reason() {
        return reason;
    }

    public String diagnosticMessage() {
        return diagnosticMessage;
    }

    public String requestId() {
        return requestId;
    }

    private static JsonNode parseError(String body) {
        if (body == null || body.isBlank()) {
            return ERROR_MAPPER.createObjectNode();
        }
        String boundedBody = body.length() > MAX_ERROR_BODY_CHARS
                ? body.substring(0, MAX_ERROR_BODY_CHARS)
                : body;
        try {
            JsonNode root = ERROR_MAPPER.readTree(boundedBody);
            JsonNode error = root == null ? null : root.path("error");
            return error != null && error.isObject()
                    ? error
                    : ERROR_MAPPER.createObjectNode();
        } catch (Exception ignored) {
            return ERROR_MAPPER.createObjectNode();
        }
    }

    private static String extractReason(JsonNode error) {
        String direct = safeIdentifier(error.path("reason").asText(""));
        if (!direct.isBlank()) {
            return direct;
        }
        JsonNode details = error.path("details");
        if (details.isArray()) {
            for (JsonNode detail : details) {
                String reason = safeIdentifier(detail.path("reason").asText(""));
                if (reason.isBlank()) {
                    reason = safeIdentifier(detail.path("metadata").path("reason").asText(""));
                }
                if (!reason.isBlank()) {
                    return reason;
                }
            }
        }
        return "";
    }

    private static String extractRequestId(HttpHeaders headers, JsonNode error) {
        if (headers != null) {
            for (String name : List.of("x-goog-request-id", "x-request-id", "request-id")) {
                String value = sanitize(headers.getFirst(name), 128);
                if (!value.isBlank()) {
                    return value;
                }
            }
        }
        String value = sanitize(error.path("requestId").asText(""), 128);
        if (value.isBlank()) {
            value = sanitize(error.path("request_id").asText(""), 128);
        }
        return value;
    }

    private static String safeIdentifier(String value) {
        String sanitized = sanitize(value, 80);
        return sanitized.matches("[A-Za-z0-9_.-]*") ? sanitized : "";
    }

    private static String sanitize(String value, int maxChars) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String sanitized = CREDENTIAL_ASSIGNMENT.matcher(value)
                .replaceAll("$1=[REDACTED]");
        sanitized = BEARER_TOKEN.matcher(sanitized).replaceAll("$1[REDACTED]");
        sanitized = API_KEY.matcher(sanitized).replaceAll("[REDACTED]");
        sanitized = QUERY_KEY.matcher(sanitized).replaceAll("$1[REDACTED]");
        sanitized = sanitized.replaceAll("[\\p{Cntrl}]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return sanitized.length() > maxChars
                ? sanitized.substring(0, maxChars)
                : sanitized;
    }

    private static String formatMessage(
            int statusCode,
            String providerStatus,
            String reason,
            String diagnosticMessage,
            String requestId
    ) {
        StringBuilder message = new StringBuilder("Gemini API returned HTTP ")
                .append(statusCode);
        if (!providerStatus.isBlank()) {
            message.append(" (").append(providerStatus).append(')');
        }
        if (!reason.isBlank()) {
            message.append(" reason=").append(reason);
        }
        if (!diagnosticMessage.isBlank()) {
            message.append(": ").append(diagnosticMessage);
        }
        if (!requestId.isBlank()) {
            message.append(" [requestId=").append(requestId).append(']');
        }
        return message.toString();
    }

    private static Duration parseRetryAfter(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return bounded(Duration.ofSeconds(Long.parseLong(value.trim())));
        } catch (NumberFormatException ignored) {
            try {
                Duration delay = Duration.between(
                        ZonedDateTime.now(),
                        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME));
                return bounded(delay.isNegative() ? Duration.ZERO : delay);
            } catch (RuntimeException invalidDate) {
                return null;
            }
        }
    }

    private static Duration bounded(Duration value) {
        if (value == null) {
            return null;
        }
        if (value.isNegative()) {
            return Duration.ZERO;
        }
        return value.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : value;
    }
}
