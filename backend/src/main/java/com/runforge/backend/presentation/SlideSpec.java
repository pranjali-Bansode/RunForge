package com.runforge.backend.presentation;

import java.util.List;
import java.util.Objects;

/**
 * One validated slide. Instances are produced only by DeckValidator, so
 * renderers can rely on: non-null fields, a layout whose required content
 * is present, and text already clipped to sensible lengths.
 */
public record SlideSpec(
        String title,
        String subtitle,
        SlideLayout layout,
        VisualType visualType,
        String visualDescription,
        String imagePrompt,
        List<String> bullets,
        String leftTitle,
        String rightTitle,
        List<String> leftBullets,
        List<String> rightBullets,
        List<String> steps,
        List<DiagramNode> nodes,
        List<DiagramEdge> edges,
        List<StatItem> stats,
        String quote,
        String quoteAuthor,
        ChartSpec chart,
        String speakerNotes,
        String purpose,
        String keyMessage,
        String transitionFromPrevious,
        List<TimelineMilestone> milestones
) {

    /** A box in a DIAGRAM slide. */
    public record DiagramNode(String id, String label) {
    }

    /** A connector between two node ids in a DIAGRAM slide. */
    public record DiagramEdge(String from, String to, String label) {
    }

    /** A big-number highlight in a STATISTICS slide. */
    public record StatItem(String value, String label) {
    }

    /** Structured chronological detail retained alongside renderer-compatible steps. */
    public record TimelineMilestone(String date, String title, String description) {
        public TimelineMilestone {
            date = nz(date);
            title = nz(title);
            description = nz(description);
        }
    }

    /**
     * Chart data. Values are real numbers (never strings), non-negative,
     * and the same length as labels. type is BAR, LINE, PIE or DOUGHNUT.
     */
    public record ChartSpec(
            String type,
            String title,
            List<String> labels,
            List<Double> values,
            String unit
    ) {
        public ChartSpec {
            type = type == null ? "BAR" : type;
            title = title == null ? "" : title;
            labels = labels == null ? List.of() : List.copyOf(labels);
            values = values == null ? List.of() : List.copyOf(values);
            unit = unit == null ? "" : unit;
        }
    }

    public SlideSpec {
        Objects.requireNonNull(layout, "layout");
        title = nz(title);
        subtitle = nz(subtitle);
        visualType = visualType == null ? VisualType.NONE : visualType;
        visualDescription = nz(visualDescription);
        imagePrompt = nz(imagePrompt);
        bullets = copy(bullets);
        leftTitle = nz(leftTitle);
        rightTitle = nz(rightTitle);
        leftBullets = copy(leftBullets);
        rightBullets = copy(rightBullets);
        steps = copy(steps);
        nodes = copy(nodes);
        edges = copy(edges);
        stats = copy(stats);
        quote = nz(quote);
        quoteAuthor = nz(quoteAuthor);
        speakerNotes = nz(speakerNotes);
        purpose = nz(purpose);
        keyMessage = nz(keyMessage);
        transitionFromPrevious = nz(transitionFromPrevious);
        milestones = copy(milestones);
    }

    /** Backward-compatible constructor for existing plans and tests. */
    public SlideSpec(
            String title,
            String subtitle,
            SlideLayout layout,
            VisualType visualType,
            String visualDescription,
            String imagePrompt,
            List<String> bullets,
            String leftTitle,
            String rightTitle,
            List<String> leftBullets,
            List<String> rightBullets,
            List<String> steps,
            List<DiagramNode> nodes,
            List<DiagramEdge> edges,
            List<StatItem> stats,
            String quote,
            String quoteAuthor,
            ChartSpec chart,
            String speakerNotes
    ) {
        this(title, subtitle, layout, visualType, visualDescription, imagePrompt,
                bullets, leftTitle, rightTitle, leftBullets, rightBullets, steps,
                nodes, edges, stats, quote, quoteAuthor, chart, speakerNotes,
                "", "", "", List.of());
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static <T> List<T> copy(List<T> list) {
        return list == null ? List.of() : List.copyOf(list);
    }
}
