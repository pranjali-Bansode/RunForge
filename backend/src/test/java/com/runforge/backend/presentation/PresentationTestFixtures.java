package com.runforge.backend.presentation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class PresentationTestFixtures {

    private PresentationTestFixtures() {
    }

    static JsonNode validThreeSlidePlan(JsonMapper mapper) {
        return plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Test presentation",
                        "subtitle", "A deterministic test deck"),
                Map.of("layout", "BULLETS", "title", "Core idea",
                        "bullets", List.of("First point", "Second point")),
                Map.of("layout", "CONCLUSION", "title", "Summary",
                        "bullets", List.of("First takeaway", "Second takeaway"))
        ));
    }

    static JsonNode allLayoutsPlan(JsonMapper mapper) {
        List<Map<String, Object>> slides = new ArrayList<>();
        for (SlideLayout layout : SlideLayout.values()) {
            slides.add(slideFor(layout));
        }
        return plan(mapper, slides);
    }

    static JsonNode plan(JsonMapper mapper, List<Map<String, Object>> slides) {
        return mapper.valueToTree(Map.of(
                "design", Map.of(
                        "recommendedTemplate", "CORPORATE",
                        "reason", "Deterministic presentation test fixture"),
                "slides", slides));
    }

    private static Map<String, Object> slideFor(SlideLayout layout) {
        String title = layout == SlideLayout.TITLE
                ? "Opening slide"
                : layout == SlideLayout.CONCLUSION
                    ? "Closing slide"
                    : layout.name().replace('_', ' ') + " example";

        return switch (layout) {
            case TITLE -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "subtitle", "A deterministic layout fixture");
            case BULLETS -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "bullets", List.of("First point", "Second point"));
            case TWO_COLUMN, COMPARISON -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "leftTitle", "Group A",
                    "rightTitle", "Group B",
                    "leftBullets", List.of("A point one", "A point two"),
                    "rightBullets", List.of("B point one", "B point two"));
            case IMAGE_FOCUS -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "visualDescription", "A clear, relevant test visual",
                    "imagePrompt", "A test subject in context",
                    "bullets", List.of("Supporting point one", "Supporting point two"));
            case TIMELINE, PROCESS -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "steps", List.of("First milestone", "Second milestone", "Final milestone"));
            case DIAGRAM -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "nodes", List.of(
                            Map.of("id", "n1", "label", "Input"),
                            Map.of("id", "n2", "label", "Transform"),
                            Map.of("id", "n3", "label", "Output")),
                    "edges", List.of(
                            Map.of("from", "n1", "to", "n2", "label", "feeds"),
                            Map.of("from", "n2", "to", "n3", "label", "produces")));
            case STATISTICS -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "stats", List.of(
                            Map.of("value", "12", "label", "Test count"),
                            Map.of("value", "24", "label", "Example count")));
            case CHART -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "chart", Map.of(
                            "type", "BAR",
                            "title", "Test values",
                            "labels", List.of("A", "B"),
                            "values", List.of(1, 2),
                            "unit", "items"));
            case QUOTE -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "quote", "A short test quotation");
            case CONCLUSION -> Map.of(
                    "layout", layout.name(),
                    "title", title,
                    "subtitle", "Thank you",
                    "bullets", List.of("First takeaway", "Second takeaway"));
        };
    }
}
