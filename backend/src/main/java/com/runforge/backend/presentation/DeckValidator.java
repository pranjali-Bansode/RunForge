package com.runforge.backend.presentation;

import tools.jackson.databind.JsonNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns raw Gemini JSON into a validated DeckSpec.
 *
 * Hard problems (no slides, too few slides, a slide with no usable content)
 * throw DeckValidationException so the planner can ask Gemini to fix them.
 *
 * Soft problems that can be repaired safely (unknown layout, a layout whose
 * required data is missing, too many items) are repaired and recorded in
 * Result.repairs(). Nothing is repaired silently.
 *
 * Layout-diversity problems are reported in Result.softIssues() so the
 * planner can request one improved attempt.
 */
@Component
public class DeckValidator {

    private static final Logger log = LoggerFactory.getLogger(DeckValidator.class);

    private static final int MAX_BULLETS = 5;
    private static final int MAX_IMAGE_BULLETS = 4;
    private static final int MAX_COLUMN_BULLETS = 4;
    private static final int MAX_CONCLUSION_BULLETS = 4;
    private static final int MAX_PROCESS_STEPS = 5;
    private static final int MAX_TIMELINE_STEPS = 6;
    private static final int MAX_DIAGRAM_NODES = 7;
    private static final int MAX_STATS = 4;
    private static final int MAX_CHART_POINTS = 8;

    public record Result(DeckSpec deck, List<String> softIssues, List<String> repairs) {
    }

    public Result validate(
            JsonNode root,
            int expectedSlides,
            DesignFamily requestedDesign,
            String presentationTitle,
            String topicHint
    ) {
        if (root == null || !root.path("slides").isArray() || root.path("slides").isEmpty()) {
            throw new DeckValidationException(
                    "The JSON must contain a non-empty \"slides\" array.");
        }

        List<String> repairs = new ArrayList<>();
        List<JsonNode> rawSlides = new ArrayList<>();
        for (JsonNode slide : root.path("slides")) {
            rawSlides.add(slide);
        }

        if (rawSlides.size() < expectedSlides) {
            throw new DeckValidationException(
                    "Exactly " + expectedSlides + " slides are required but only "
                            + rawSlides.size() + " were returned.");
        }

        if (rawSlides.size() > expectedSlides) {
            // Keep the opening slides and the closing slide; drop the surplus
            // just before the conclusion.
            JsonNode last = rawSlides.get(rawSlides.size() - 1);
            List<JsonNode> trimmed = new ArrayList<>(rawSlides.subList(0, expectedSlides - 1));
            trimmed.add(last);
            repairs.add("Received " + rawSlides.size() + " slides; trimmed to "
                    + expectedSlides + " by removing surplus slides before the conclusion.");
            rawSlides = trimmed;
        }

        List<SlideSpec> slides = new ArrayList<>();
        for (int i = 0; i < rawSlides.size(); i++) {
            slides.add(buildSlide(
                    rawSlides.get(i), i + 1, expectedSlides, presentationTitle, repairs));
        }

        DesignFamily design;
        String reason;
        if (requestedDesign != null) {
            design = requestedDesign;
            reason = "Selected by the user.";
        } else {
            JsonNode designNode = root.path("design");
            Optional<DesignFamily> recommended =
                    DesignFamily.parse(designNode.path("recommendedTemplate").asText(""));
            if (recommended.isPresent()) {
                design = recommended.get();
                reason = clip(designNode.path("reason").asText(""), 200);
                if (reason.isBlank()) {
                    reason = "Chosen automatically for this topic.";
                }
            } else {
                design = DesignFamily.suggestFor(topicHint);
                reason = "Chosen automatically from the topic keywords.";
                repairs.add("Gemini did not return a valid design family; used "
                        + design.name() + " based on the topic.");
            }
        }

        List<String> softIssues = findSoftIssues(slides);
        String storyArc = clip(root.path("storyArc").asText(""), 500);
        DeckSpec deck = new DeckSpec(presentationTitle, design, reason, slides, storyArc);
        return new Result(deck, softIssues, repairs);
    }

    // ------------------------------------------------------------------
    // Slide building
    // ------------------------------------------------------------------

    private SlideSpec buildSlide(
            JsonNode node,
            int number,
            int total,
            String presentationTitle,
            List<String> repairs
    ) {
        Draft d = parseDraft(node, number, repairs);
        boolean first = number == 1;
        boolean last = number == total;

        if (first) {
            if (!"TITLE".equalsIgnoreCase(d.rawLayout.trim())) {
                repairs.add("Slide 1: layout forced to TITLE (was \"" + d.rawLayout + "\").");
            }
            d.layout = SlideLayout.TITLE;
            if (d.title.isBlank()) {
                d.title = clip(presentationTitle, 70);
            }
        } else if (last) {
            if (!"CONCLUSION".equalsIgnoreCase(d.rawLayout.trim())) {
                repairs.add("Slide " + number + ": layout forced to CONCLUSION (was \""
                        + d.rawLayout + "\").");
            }
            d.layout = SlideLayout.CONCLUSION;
            requireTitle(d);
            if (d.bullets.isEmpty()) {
                d.bullets = collectFallbackBullets(d);
            }
            if (d.bullets.isEmpty()) {
                throw new DeckValidationException(
                        "The conclusion slide (slide " + number + ") has no key takeaways in \"bullets\".");
            }
        } else {
            requireTitle(d);
            SlideLayout requested = SlideLayout.parse(d.rawLayout).orElse(null);
            if (requested == null) {
                repairs.add("Slide " + number + ": unsupported layout \"" + d.rawLayout
                        + "\" replaced by BULLETS.");
                requested = SlideLayout.BULLETS;
            } else if (requested == SlideLayout.TITLE || requested == SlideLayout.CONCLUSION) {
                repairs.add("Slide " + number + ": " + requested
                        + " is only allowed on the first/last slide; replaced by BULLETS.");
                requested = SlideLayout.BULLETS;
            }
            d.layout = requested;
            fitLayout(d, repairs);
        }

        applyCaps(d);
        return d.toSpec();
    }

    private void requireTitle(Draft d) {
        if (d.title.isBlank()) {
            throw new DeckValidationException("Slide " + d.number + " has no title.");
        }
    }

    private void fitLayout(Draft d, List<String> repairs) {
        switch (d.layout) {
            case TWO_COLUMN, COMPARISON -> fitColumns(d, repairs);
            case TIMELINE, PROCESS -> fitSequence(d, repairs);
            case DIAGRAM -> fitDiagram(d, repairs);
            case STATISTICS -> fitStatistics(d, repairs);
            case CHART -> fitChart(d, repairs);
            case QUOTE -> {
                if (d.quote.isBlank()) {
                    downgrade(d, repairs, "it has no quote");
                }
            }
            case IMAGE_FOCUS, BULLETS -> {
                if (d.bullets.isEmpty()) {
                    downgrade(d, repairs, "it has no bullets");
                }
            }
            default -> {
            }
        }
    }

    private void fitColumns(Draft d, List<String> repairs) {
        if (d.left.isEmpty() || d.right.isEmpty()) {
            List<String> all = new ArrayList<>(d.left);
            all.addAll(d.right);
            all.addAll(d.bullets);
            if (all.size() < 2) {
                downgrade(d, repairs, "it has no content for two columns");
                return;
            }
            int half = (all.size() + 1) / 2;
            d.left = new ArrayList<>(all.subList(0, half));
            d.right = new ArrayList<>(all.subList(half, all.size()));
            repairs.add("Slide " + d.number + ": column content was missing on one side; "
                    + "split the available points across both columns.");
        }

        if (d.leftTitle.isBlank() || d.rightTitle.isBlank()) {
            if (d.layout == SlideLayout.COMPARISON) {
                repairs.add("Slide " + d.number
                        + ": COMPARISON needs both side titles; changed to TWO_COLUMN.");
                d.layout = SlideLayout.TWO_COLUMN;
            }
            if (d.leftTitle.isBlank()) {
                d.leftTitle = "Key points";
            }
            if (d.rightTitle.isBlank()) {
                d.rightTitle = "Details";
            }
        }
    }

    private void fitSequence(Draft d, List<String> repairs) {
        if (d.layout == SlideLayout.TIMELINE && d.milestones.size() >= 2) {
            d.steps = d.milestones.stream()
                    .map(this::timelineStep)
                    .toList();
        }

        if (d.steps.size() < 2) {
            if (d.bullets.size() >= 2) {
                d.steps = new ArrayList<>(d.bullets);
                repairs.add("Slide " + d.number + ": no steps provided; used the bullets as steps.");
            } else {
                downgrade(d, repairs, "it has fewer than 2 steps");
            }
        }
    }

    private void fitDiagram(Draft d, List<String> repairs) {
        d.nodes = limit(d.nodes, MAX_DIAGRAM_NODES);

        Map<String, String> idByKey = new HashMap<>();
        for (SlideSpec.DiagramNode node : d.nodes) {
            idByKey.put(node.id().toLowerCase(Locale.ROOT), node.id());
        }
        for (SlideSpec.DiagramNode node : d.nodes) {
            idByKey.putIfAbsent(node.label().toLowerCase(Locale.ROOT), node.id());
        }

        List<SlideSpec.DiagramEdge> cleaned = new ArrayList<>();
        Set<String> seenPairs = new HashSet<>();
        for (SlideSpec.DiagramEdge edge : d.edges) {
            String from = idByKey.get(edge.from().toLowerCase(Locale.ROOT));
            String to = idByKey.get(edge.to().toLowerCase(Locale.ROOT));
            if (from == null || to == null || from.equals(to)) {
                continue;
            }
            if (seenPairs.add(from + "->" + to)) {
                cleaned.add(new SlideSpec.DiagramEdge(from, to, edge.label()));
            }
        }
        if (cleaned.size() != d.edges.size()) {
            repairs.add("Slide " + d.number + ": removed " + (d.edges.size() - cleaned.size())
                    + " invalid or duplicate diagram connector(s).");
        }
        d.edges = cleaned;

        if (d.nodes.size() < 3 || d.edges.size() < 2) {
            if (d.steps.size() >= 3) {
                d.layout = SlideLayout.PROCESS;
                repairs.add("Slide " + d.number
                        + ": diagram data was incomplete; changed to PROCESS using the steps.");
            } else {
                downgrade(d, repairs, "its diagram needs at least 3 nodes and 2 valid connectors");
            }
        }
    }

    private void fitStatistics(Draft d, List<String> repairs) {
        if (d.stats.size() < 2) {
            if (d.chart != null) {
                d.layout = SlideLayout.CHART;
                repairs.add("Slide " + d.number
                        + ": fewer than 2 statistics; changed to CHART using the chart data.");
            } else {
                downgrade(d, repairs, "it has fewer than 2 statistics");
            }
        }
    }

    private void fitChart(Draft d, List<String> repairs) {
        if (d.chart == null) {
            if (d.stats.size() >= 2) {
                d.layout = SlideLayout.STATISTICS;
                repairs.add("Slide " + d.number
                        + ": chart data was missing or invalid; changed to STATISTICS.");
            } else {
                downgrade(d, repairs, "its chart data is missing or invalid");
            }
        }
    }

    /** Falls back to BULLETS, reusing whatever text the slide has. Never produces an empty slide. */
    private void downgrade(Draft d, List<String> repairs, String reason) {
        SlideLayout from = d.layout;
        d.layout = SlideLayout.BULLETS;
        if (d.bullets.isEmpty()) {
            d.bullets = collectFallbackBullets(d);
        }
        if (d.bullets.isEmpty()) {
            throw new DeckValidationException(
                    "Slide " + d.number + " (\"" + d.title + "\") has no usable content for layout "
                            + from + ".");
        }
        if (from != SlideLayout.BULLETS) {
            repairs.add("Slide " + d.number + ": layout changed from " + from
                    + " to BULLETS because " + reason + ".");
        }
    }

    private List<String> collectFallbackBullets(Draft d) {
        List<String> out = new ArrayList<>();
        out.addAll(d.steps);
        out.addAll(d.left);
        out.addAll(d.right);
        for (SlideSpec.StatItem stat : d.stats) {
            out.add(stat.value() + " - " + stat.label());
        }
        for (SlideSpec.DiagramNode node : d.nodes) {
            out.add(node.label());
        }
        if (!d.quote.isBlank()) {
            out.add(d.quote);
        }
        if (out.isEmpty() && !d.subtitle.isBlank()) {
            out.add(d.subtitle);
        }
        return out;
    }

    private void applyCaps(Draft d) {
        switch (d.layout) {
            case BULLETS -> d.bullets = limit(d.bullets, MAX_BULLETS);
            case IMAGE_FOCUS -> d.bullets = limit(d.bullets, MAX_IMAGE_BULLETS);
            case CONCLUSION -> d.bullets = limit(d.bullets, MAX_CONCLUSION_BULLETS);
            case TWO_COLUMN, COMPARISON -> {
                d.left = limit(d.left, MAX_COLUMN_BULLETS);
                d.right = limit(d.right, MAX_COLUMN_BULLETS);
            }
            case PROCESS -> d.steps = limit(d.steps, MAX_PROCESS_STEPS);
            case TIMELINE -> {
                d.steps = limit(d.steps, MAX_TIMELINE_STEPS);
                d.milestones = limit(d.milestones, MAX_TIMELINE_STEPS);
            }
            case STATISTICS -> d.stats = limit(d.stats, MAX_STATS);
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------
    // Layout diversity
    // ------------------------------------------------------------------

    private List<String> findSoftIssues(List<SlideSpec> slides) {
        List<String> issues = new ArrayList<>();
        int n = slides.size();

        for (int i = 1; i < n; i++) {
            if (slides.get(i).layout() == slides.get(i - 1).layout()) {
                issues.add("Slides " + i + " and " + (i + 1) + " both use "
                        + slides.get(i).layout() + ". Never use the same layout twice in a row.");
            }
        }

        if (n >= 6) {
            long bulletSlides = slides.stream()
                    .filter(s -> s.layout() == SlideLayout.BULLETS)
                    .count();
            if (bulletSlides > Math.ceil(n * 0.4)) {
                issues.add(bulletSlides + " of " + n
                        + " slides use BULLETS. Use BULLETS on at most 40 percent of the slides.");
            }

            long distinct = slides.stream().map(SlideSpec::layout).distinct().count();
            if (distinct < 5) {
                issues.add("Only " + distinct
                        + " different layouts were used. Use at least 5 different layouts.");
            }
        }
        return issues;
    }

    // ------------------------------------------------------------------
    // Parsing helpers
    // ------------------------------------------------------------------

    private Draft parseDraft(JsonNode n, int number, List<String> repairs) {
        Draft d = new Draft(number);
        d.title = clip(n.path("title").asText(""), 70);
        d.subtitle = clip(n.path("subtitle").asText(""), 120);
        d.purpose = clip(n.path("purpose").asText(""), 180);
        d.keyMessage = clip(n.path("keyMessage").asText(""), 180);
        d.transitionFromPrevious = clip(n.path("transitionFromPrevious").asText(""), 180);
        d.rawLayout = n.path("layout").asText("");
        d.visual = VisualType.parse(n.path("visualType").asText("")).orElse(VisualType.NONE);
        d.visualDescription = clip(n.path("visualDescription").asText(""), 240);
        d.imagePrompt = clip(n.path("imagePrompt").asText(""), 300);
        d.quote = stripQuoteMarks(clip(n.path("quote").asText(""), 220));
        d.quoteAuthor = clip(n.path("quoteAuthor").asText(""), 60);
        d.notes = clip(n.path("speakerNotes").asText(""), 600);
        d.leftTitle = clip(n.path("leftTitle").asText(""), 40);
        d.rightTitle = clip(n.path("rightTitle").asText(""), 40);
        d.bullets = strings(n.path("bullets"), 8, 110);
        d.left = strings(n.path("leftBullets"), 8, 110);
        d.right = strings(n.path("rightBullets"), 8, 110);
        d.steps = strings(n.path("steps"), 8, 50);
        d.milestones = parseMilestones(n.path("milestones"), number, repairs);
        d.nodes = parseNodes(n.path("nodes"));
        d.edges = parseEdges(n.path("edges"));
        d.stats = parseStats(n.path("stats"));
        d.chart = parseChart(n.path("chart"));
        return d;
    }

    private List<SlideSpec.TimelineMilestone> parseMilestones(
            JsonNode array,
            int slideNumber,
            List<String> repairs
    ) {
        List<SlideSpec.TimelineMilestone> milestones = new ArrayList<>();
        if (array == null || array.isMissingNode() || array.isNull()) {
            return milestones;
        }
        if (!array.isArray()) {
            repairs.add("Slide " + slideNumber
                    + ": ignored milestones because they were not an array.");
            return milestones;
        }

        int invalid = 0;
        for (JsonNode item : array) {
            if (!item.isObject()) {
                invalid++;
                continue;
            }
            String title = clip(firstNonBlank(
                    item.path("title").asText(""),
                    item.path("label").asText("")), 50);
            if (title.isBlank()) {
                invalid++;
                continue;
            }
            milestones.add(new SlideSpec.TimelineMilestone(
                    clip(item.path("date").asText(""), 40),
                    title,
                    clip(item.path("description").asText(""), 100)
            ));
            if (milestones.size() >= MAX_TIMELINE_STEPS) {
                break;
            }
        }
        if (invalid > 0) {
            repairs.add("Slide " + slideNumber + ": removed " + invalid
                    + " incomplete timeline milestone(s).");
        }
        if (array.size() > MAX_TIMELINE_STEPS) {
            repairs.add("Slide " + slideNumber + ": limited timeline milestones to "
                    + MAX_TIMELINE_STEPS + ".");
        }
        return milestones;
    }

    private String timelineStep(SlideSpec.TimelineMilestone milestone) {
        return milestone.date().isBlank()
                ? milestone.title()
                : milestone.date() + " — " + milestone.title();
    }

    private List<String> strings(JsonNode array, int maxItems, int maxLength) {
        List<String> out = new ArrayList<>();
        if (array == null) {
            return out;
        }
        if (!array.isArray()) {
            String single = clip(array.asText(""), maxLength);
            if (!single.isBlank()) {
                out.add(single);
            }
            return out;
        }
        for (JsonNode element : array) {
            String text = clip(elementText(element), maxLength);
            if (!text.isBlank()) {
                out.add(text);
            }
            if (out.size() >= maxItems) {
                break;
            }
        }
        return out;
    }

    private String elementText(JsonNode element) {
        if (element.isObject()) {
            return firstNonBlank(
                    element.path("label").asText(""),
                    element.path("title").asText(""),
                    element.path("text").asText(""),
                    element.path("name").asText(""),
                    element.path("step").asText(""),
                    element.path("description").asText(""));
        }
        return element.asText("");
    }

    private List<SlideSpec.DiagramNode> parseNodes(JsonNode array) {
        List<SlideSpec.DiagramNode> out = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode element : array) {
            String label;
            String id;
            if (element.isObject()) {
                label = clip(firstNonBlank(
                        element.path("label").asText(""),
                        element.path("name").asText("")), 40);
                id = clip(element.path("id").asText(""), 40);
            } else {
                label = clip(element.asText(""), 40);
                id = label;
            }
            if (id.isBlank()) {
                id = label;
            }
            if (label.isBlank()) {
                label = id;
            }
            if (label.isBlank()) {
                continue;
            }
            if (!seen.add(id.toLowerCase(Locale.ROOT))) {
                continue;
            }
            out.add(new SlideSpec.DiagramNode(id, label));
            if (out.size() >= 8) {
                break;
            }
        }
        return out;
    }

    private List<SlideSpec.DiagramEdge> parseEdges(JsonNode array) {
        List<SlideSpec.DiagramEdge> out = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return out;
        }
        for (JsonNode element : array) {
            if (!element.isObject()) {
                continue;
            }
            String from = clip(firstNonBlank(
                    element.path("from").asText(""),
                    element.path("source").asText("")), 40);
            String to = clip(firstNonBlank(
                    element.path("to").asText(""),
                    element.path("target").asText("")), 40);
            String label = clip(element.path("label").asText(""), 30);
            if (!from.isBlank() && !to.isBlank()) {
                out.add(new SlideSpec.DiagramEdge(from, to, label));
            }
            if (out.size() >= 14) {
                break;
            }
        }
        return out;
    }

    private List<SlideSpec.StatItem> parseStats(JsonNode array) {
        List<SlideSpec.StatItem> out = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return out;
        }
        for (JsonNode element : array) {
            if (!element.isObject()) {
                continue;
            }
            String value = clip(element.path("value").asText(""), 14);
            String label = clip(element.path("label").asText(""), 50);
            if (!value.isBlank() && !label.isBlank()) {
                out.add(new SlideSpec.StatItem(value, label));
            }
            if (out.size() >= 6) {
                break;
            }
        }
        return out;
    }

    /**
     * Returns null unless the chart is genuinely drawable: matching label and
     * value counts (2 to 8), every value a real non-negative number, and at
     * least one value above zero. Negative values are not supported yet.
     */
    private SlideSpec.ChartSpec parseChart(JsonNode chart) {
        if (chart == null || !chart.isObject()) {
            return null;
        }
        JsonNode labelsNode = chart.path("labels");
        JsonNode valuesNode = chart.path("values");
        if (!labelsNode.isArray() || !valuesNode.isArray()) {
            return null;
        }
        int count = labelsNode.size();
        if (count < 2 || count > MAX_CHART_POINTS || valuesNode.size() != count) {
            return null;
        }

        List<String> labels = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        boolean anyPositive = false;
        double sum = 0;

        for (int i = 0; i < count; i++) {
            String label = clip(labelsNode.get(i).asText(""), 30);
            Double value = parseNumber(valuesNode.get(i));
            if (label.isBlank() || value == null || value < 0) {
                return null;
            }
            labels.add(label);
            values.add(value);
            sum += value;
            anyPositive |= value > 0;
        }
        if (!anyPositive) {
            return null;
        }

        String type = chart.path("type").asText("BAR").trim().toUpperCase(Locale.ROOT);
        if (!Set.of("BAR", "LINE", "PIE", "DOUGHNUT").contains(type)) {
            type = "BAR";
        }
        if ((type.equals("PIE") || type.equals("DOUGHNUT")) && sum <= 0) {
            type = "BAR";
        }

        return new SlideSpec.ChartSpec(
                type,
                clip(chart.path("title").asText(""), 80),
                labels,
                values,
                clip(chart.path("unit").asText(""), 12));
    }

    private Double parseNumber(JsonNode node) {
        if (node == null) {
            return null;
        }
        try {
            double value;
            if (node.isNumber()) {
                value = node.asDouble();
            } else {
                String text = node.asText("")
                        .replace(",", "")
                        .replace("%", "")
                        .replace("$", "")
                        .trim();
                if (text.isBlank()) {
                    return null;
                }
                value = Double.parseDouble(text);
            }
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Text helpers
    // ------------------------------------------------------------------

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static String stripQuoteMarks(String text) {
        return text.replaceAll("^[\"“”]+|[\"“”]+$", "").trim();
    }

    /** Collapses whitespace, strips simple markdown and list markers, and shortens at a word boundary. */
    static String clip(String raw, int max) {
        if (raw == null) {
            return "";
        }
        String text = raw
                .replace("**", "")
                .replace("`", "")
                .replaceAll("\\s+", " ")
                .replaceAll("^[\\-•*]\\s+", "")
                .trim();
        if (text.length() <= max) {
            return text;
        }
        int cut = text.lastIndexOf(' ', max - 1);
        if (cut < max / 2) {
            cut = max - 1;
        }
        return text.substring(0, cut).trim() + "…";
    }

    private static <T> List<T> limit(List<T> list, int max) {
        return list.size() <= max ? list : new ArrayList<>(list.subList(0, max));
    }

    // ------------------------------------------------------------------
    // Mutable working copy of a slide
    // ------------------------------------------------------------------

    private static final class Draft {
        final int number;
        String rawLayout = "";
        SlideLayout layout = SlideLayout.BULLETS;
        VisualType visual = VisualType.NONE;
        String title = "";
        String subtitle = "";
        String purpose = "";
        String keyMessage = "";
        String transitionFromPrevious = "";
        String visualDescription = "";
        String imagePrompt = "";
        String quote = "";
        String quoteAuthor = "";
        String notes = "";
        String leftTitle = "";
        String rightTitle = "";
        List<String> bullets = new ArrayList<>();
        List<String> left = new ArrayList<>();
        List<String> right = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        List<SlideSpec.TimelineMilestone> milestones = new ArrayList<>();
        List<SlideSpec.DiagramNode> nodes = new ArrayList<>();
        List<SlideSpec.DiagramEdge> edges = new ArrayList<>();
        List<SlideSpec.StatItem> stats = new ArrayList<>();
        SlideSpec.ChartSpec chart;

        Draft(int number) {
            this.number = number;
        }

        SlideSpec toSpec() {
            VisualType visualType = switch (layout) {
                case IMAGE_FOCUS -> VisualType.IMAGE;
                case PROCESS -> VisualType.PROCESS;
                case TIMELINE -> VisualType.TIMELINE;
                case DIAGRAM -> VisualType.DIAGRAM;
                case CHART, STATISTICS -> VisualType.CHART;
                default -> {
                    if (visual == VisualType.ICON) {
                        yield VisualType.ICON;
                    }
                    if (visual == VisualType.IMAGE && !imagePrompt.isBlank()) {
                        yield VisualType.IMAGE;
                    }
                    yield VisualType.NONE;
                }
            };

            return new SlideSpec(
                    title, subtitle, layout, visualType,
                    visualDescription, imagePrompt,
                    bullets, leftTitle, rightTitle, left, right,
                    steps, nodes, edges, stats,
                    quote, quoteAuthor, chart, notes,
                    purpose, keyMessage, transitionFromPrevious, milestones);
        }
    }
}
