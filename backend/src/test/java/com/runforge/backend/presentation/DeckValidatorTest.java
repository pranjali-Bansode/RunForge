package com.runforge.backend.presentation;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DeckValidatorTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final DeckValidator validator = new DeckValidator();

    @Test
    void validatesWorkingThreeSlideDeckWithTitleAndConclusionBoundaries() {
        DeckValidator.Result result = validator.validate(
                PresentationTestFixtures.validThreeSlidePlan(mapper),
                3,
                DesignFamily.CORPORATE,
                "Test presentation",
                "Test presentation education");

        assertEquals(3, result.deck().slides().size());
        assertEquals(SlideLayout.TITLE, result.deck().slides().get(0).layout());
        assertEquals(SlideLayout.CONCLUSION,
                result.deck().slides().get(2).layout());
        assertTrue(result.softIssues().isEmpty());
    }

    @Test
    void acceptsExistingPlansThatOmitNewStoryMetadata() {
        DeckValidator.Result result = validator.validate(
                PresentationTestFixtures.validThreeSlidePlan(mapper),
                3,
                DesignFamily.CORPORATE,
                "Test presentation",
                "Test presentation");

        assertEquals("", result.deck().storyArc());
        assertEquals("", result.deck().slides().get(1).purpose());
        assertEquals("", result.deck().slides().get(1).keyMessage());
        assertEquals("", result.deck().slides().get(1).transitionFromPrevious());
        assertTrue(result.deck().slides().get(1).milestones().isEmpty());
    }

    @Test
    void parsesStructuredTimelineMilestonesAndBuildsLegacyRendererSteps() {
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "AI history"),
                Map.of("layout", "TIMELINE", "title", "Key developments",
                        "milestones", List.of(
                                Map.of("date", "1950", "title", "Early foundations",
                                        "description", "Formal ideas emerge"),
                                Map.of("date", "2012", "title", "Deep learning growth",
                                        "description", "Neural networks scale"),
                                Map.of("date", "2022", "title", "Generative AI adoption",
                                        "description", "Tools reach broad audiences"))),
                Map.of("layout", "CONCLUSION", "title", "What changed",
                        "bullets", List.of("AI moved into daily work"))));

        SlideSpec timeline = validator.validate(
                plan, 3, DesignFamily.CORPORATE, "AI history", "AI history")
                .deck().slides().get(1);

        assertEquals(3, timeline.milestones().size());
        assertEquals("1950", timeline.milestones().get(0).date());
        assertEquals("Early foundations", timeline.milestones().get(0).title());
        assertEquals("1950 — Early foundations", timeline.steps().get(0));
        assertEquals(3, timeline.steps().size());
    }

    @Test
    void repairsIncompleteOptionalMilestonesUsingLegacyTimelineSteps() {
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "History"),
                Map.of("layout", "TIMELINE", "title", "History milestones",
                        "steps", List.of("Early period", "Modern period"),
                        "milestones", List.of(
                                Map.of("date", "unknown", "description", "No title"),
                                "malformed item")),
                Map.of("layout", "CONCLUSION", "title", "Closing",
                        "bullets", List.of("Takeaway"))));

        DeckValidator.Result result = validator.validate(
                plan, 3, DesignFamily.CORPORATE, "History", "History");
        SlideSpec timeline = result.deck().slides().get(1);

        assertEquals(SlideLayout.TIMELINE, timeline.layout());
        assertTrue(timeline.milestones().isEmpty());
        assertEquals(List.of("Early period", "Modern period"), timeline.steps());
        assertTrue(result.repairs().stream()
                .anyMatch(s -> s.contains("incomplete timeline milestone")));
    }

    @Test
    void rejectsChartWithoutValidEssentialDataOrFallbackContent() {
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Data"),
                Map.of("layout", "CHART", "title", "Invalid chart",
                        "chart", Map.of("type", "BAR", "labels", List.of("A", "B"),
                                "values", List.of(1))),
                Map.of("layout", "CONCLUSION", "title", "Closing",
                        "bullets", List.of("Takeaway"))));

        assertThrows(DeckValidationException.class,
                () -> validator.validate(plan, 3, DesignFamily.CORPORATE, "Data", "Data"));
    }

    @Test
    void rejectsFewerThanTheRequestedNumberOfSlides() {
        JsonNode twoSlides = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Opening"),
                Map.of("layout", "CONCLUSION", "title", "Closing",
                        "bullets", List.of("Takeaway"))));

        DeckValidationException error = assertThrows(
                DeckValidationException.class,
                () -> validator.validate(twoSlides, 3, DesignFamily.CORPORATE,
                        "Test", "Test"));

        assertTrue(error.getMessage().contains("Exactly 3 slides are required"));
    }

    @Test
    void trimsSurplusSlidesAndPreservesTheFinalSlide() {
        List<Map<String, Object>> slides = new ArrayList<>(List.of(
                Map.of("layout", "TITLE", "title", "Opening"),
                Map.of("layout", "BULLETS", "title", "Keep this",
                        "bullets", List.of("Point")),
                Map.of("layout", "BULLETS", "title", "Trim this",
                        "bullets", List.of("Point")),
                Map.of("layout", "CONCLUSION", "title", "Closing",
                        "bullets", List.of("Takeaway"))));
        DeckValidator.Result result = validator.validate(
                PresentationTestFixtures.plan(mapper, slides),
                3,
                DesignFamily.CORPORATE,
                "Test",
                "Test");

        assertEquals(3, result.deck().slides().size());
        assertEquals("Keep this", result.deck().slides().get(1).title());
        assertEquals("Closing", result.deck().slides().get(2).title());
        assertTrue(result.repairs().stream().anyMatch(s -> s.contains("trimmed to 3")));
    }

    @Test
    void forcesTitleAndConclusionLayoutsAndRepairsUnsupportedMiddleLayout() {
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "BULLETS", "title", "Opening",
                        "bullets", List.of("Opening point")),
                Map.of("layout", "NOT_A_LAYOUT", "title", "Middle",
                        "bullets", List.of("Middle point")),
                Map.of("layout", "BULLETS", "title", "Closing",
                        "bullets", List.of("Takeaway"))));

        DeckValidator.Result result = validator.validate(
                plan, 3, DesignFamily.CORPORATE, "Test", "Test");

        assertEquals(SlideLayout.TITLE, result.deck().slides().get(0).layout());
        assertEquals(SlideLayout.BULLETS, result.deck().slides().get(1).layout());
        assertEquals(SlideLayout.CONCLUSION, result.deck().slides().get(2).layout());
        assertTrue(result.repairs().stream().anyMatch(s -> s.contains("forced to TITLE")));
        assertTrue(result.repairs().stream().anyMatch(s -> s.contains("unsupported layout")));
        assertTrue(result.repairs().stream().anyMatch(s -> s.contains("forced to CONCLUSION")));
    }

    @Test
    void validatesEveryCurrentlySupportedSlideLayout() {
        DeckValidator.Result result = validator.validate(
                PresentationTestFixtures.allLayoutsPlan(mapper),
                SlideLayout.values().length,
                DesignFamily.CORPORATE,
                "All layouts",
                "Layout coverage");

        assertEquals(SlideLayout.values().length, result.deck().slides().size());
        for (int i = 0; i < SlideLayout.values().length; i++) {
            assertEquals(SlideLayout.values()[i], result.deck().slides().get(i).layout(),
                    "Layout at index " + i + " should remain valid");
        }
        assertTrue(result.repairs().isEmpty(), result.repairs().toString());
        assertTrue(result.softIssues().isEmpty(), result.softIssues().toString());
    }

    @Test
    void removesInvalidSelfAndDuplicateDiagramEdgesButKeepsValidConnections() {
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Opening"),
                Map.of("layout", "DIAGRAM", "title", "System links",
                        "nodes", List.of(
                                Map.of("id", "n1", "label", "Input"),
                                Map.of("id", "n2", "label", "Process"),
                                Map.of("id", "n3", "label", "Output")),
                        "edges", List.of(
                                Map.of("from", "n1", "to", "n2", "label", "valid"),
                                Map.of("from", "n2", "to", "n3", "label", "valid"),
                                Map.of("from", "missing", "to", "n1", "label", "invalid"),
                                Map.of("from", "n1", "to", "n1", "label", "self"),
                                Map.of("from", "n1", "to", "n2", "label", "duplicate"))),
                Map.of("layout", "CONCLUSION", "title", "Closing",
                        "bullets", List.of("Takeaway"))));

        DeckValidator.Result result = validator.validate(
                plan, 3, DesignFamily.CORPORATE, "Test", "Test");
        SlideSpec diagram = result.deck().slides().get(1);

        assertEquals(SlideLayout.DIAGRAM, diagram.layout());
        assertEquals(3, diagram.nodes().size());
        assertEquals(2, diagram.edges().size());
        assertTrue(diagram.edges().stream().allMatch(edge ->
                SetSupport.containsNode(diagram, edge.from())
                        && SetSupport.containsNode(diagram, edge.to())));
        assertTrue(result.repairs().stream().anyMatch(s -> s.contains("removed 3 invalid")));
    }

    private static final class SetSupport {
        private static boolean containsNode(SlideSpec slide, String id) {
            return slide.nodes().stream().anyMatch(node -> node.id().equals(id));
        }
    }
}
