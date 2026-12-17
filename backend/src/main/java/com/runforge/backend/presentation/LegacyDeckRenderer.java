package com.runforge.backend.presentation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import org.apache.poi.sl.usermodel.ShapeType;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFAutoShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextParagraph;
import org.apache.poi.xslf.usermodel.XSLFTextRun;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.util.List;

/**
 * TEMPORARY renderer (Phase 2 bridge).
 *
 * This is the original rendering code moved out of PresentationGenerationService,
 * so the pipeline keeps producing a PPTX while the new planning and validation
 * layer is introduced. The only changes from the original:
 *  - it receives a validated DeckSpec instead of raw JSON,
 *  - colors and fonts come from the selected DesignFamily,
 *  - it is created per render, so it holds no shared state.
 *
 * Phase 3 replaces it with one distinct renderer per layout, and this class
 * will be deleted.
 */
final class LegacyDeckRenderer {

    private final JsonMapper mapper;
    private String headingFont = "Calibri";
    private String bodyFont = "Calibri";

    /**
     * Colors used consistently across every slide in one presentation.
     */
    private static class PresentationTheme {
        private final Color background;
        private final Color surface;
        private final Color primary;
        private final Color accent;
        private final Color text;
        private final Color muted;

        private PresentationTheme(Color background, Color surface,
                                  Color primary, Color accent,
                                  Color text, Color muted) {
            this.background = background;
            this.surface = surface;
            this.primary = primary;
            this.accent = accent;
            this.text = text;
            this.muted = muted;
        }
    }

    LegacyDeckRenderer(JsonMapper mapper) {
        this.mapper = mapper;
    }

    byte[] render(String presentationTitle, DeckSpec deck) throws Exception {

        DesignFamily family = deck.design();
        headingFont = family.headingFont();
        bodyFont = family.bodyFont();

        DesignFamily.Palette p = family.palette();
        PresentationTheme theme = new PresentationTheme(
                DesignFamily.Palette.color(p.background()),
                DesignFamily.Palette.color(p.surface()),
                DesignFamily.Palette.color(p.primary()),
                DesignFamily.Palette.color(p.accent()),
                DesignFamily.Palette.color(p.text()),
                DesignFamily.Palette.color(p.muted())
        );

        List<SlideSpec> slides = deck.slides();
        if (slides.isEmpty()) {
            throw new IllegalStateException("No slides were generated");
        }

        try (XMLSlideShow ppt = new XMLSlideShow();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            ppt.setPageSize(new Dimension(960, 540));

            for (int i = 0; i < slides.size(); i++) {
                JsonNode slideData = toNode(slides.get(i));
                XSLFSlide slide = ppt.createSlide();
                slide.getBackground().setFillColor(theme.background);

                if (i == 0) {
                    createTitleSlide(slide, presentationTitle, slideData, theme);
                } else {
                    createContentSlide(
                            slide, slideData, i + 1, slides.size(), theme
                    );
                }
            }

            ppt.write(output);
            return output.toByteArray();
        }
    }

    /**
     * Converts a validated slide into the JSON shape the original renderer reads.
     */
    private JsonNode toNode(SlideSpec spec) {
        ObjectNode node = mapper.createObjectNode();
        node.put("title", spec.title());
        node.put("subtitle", spec.subtitle());
        node.put("layout", spec.layout().name());
        node.put("visualDescription", spec.visualDescription());
        node.put("imagePrompt", spec.imagePrompt());
        node.put("quote", spec.quote());
        node.put("leftTitle", spec.leftTitle());
        node.put("rightTitle", spec.rightTitle());

        fill(node.putArray("bullets"), spec.bullets());
        fill(node.putArray("leftBullets"), spec.leftBullets());
        fill(node.putArray("rightBullets"), spec.rightBullets());

        ArrayNode steps = node.putArray("steps");
        if (spec.layout() == SlideLayout.DIAGRAM && !spec.nodes().isEmpty()) {
            for (SlideSpec.DiagramNode diagramNode : spec.nodes()) {
                steps.add(diagramNode.label());
            }
        } else {
            fill(steps, spec.steps());
        }

        ObjectNode chart = node.putObject("chart");
        ArrayNode labels = chart.putArray("labels");
        ArrayNode values = chart.putArray("values");
        if (spec.layout() == SlideLayout.STATISTICS && !spec.stats().isEmpty()) {
            for (SlideSpec.StatItem stat : spec.stats()) {
                labels.add(stat.label());
                values.add(stat.value());
            }
        } else if (spec.chart() != null) {
            for (String label : spec.chart().labels()) {
                labels.add(label);
            }
            for (Double value : spec.chart().values()) {
                values.add(value);
            }
        }
        return node;
    }

    private void fill(ArrayNode target, List<String> items) {
        for (String item : items) {
            target.add(item);
        }
    }

    /**
     * First slide design.
     */
    private void createTitleSlide(
            XSLFSlide slide,
            String presentationTitle,
            JsonNode data,
            PresentationTheme theme
    ) {

        addRectangle(slide, 0, 0, 18, 540, theme.primary);
        addRectangle(slide, 70, 95, 110, 7, theme.accent);

        String title = data.path("title").asText(presentationTitle);
        if (title.isBlank()) {
            title = presentationTitle;
        }

        String subtitle = data.path("subtitle").asText("");

        addText(slide, title, 70, 145, 820, 130, 34, theme.text, true);

        if (!subtitle.isBlank()) {
            addText(slide, subtitle, 75, 290, 780, 65, 19, theme.muted, false);
        }

        addText(slide, "POWERED BY RUNFORGE", 75, 455, 500, 30, 11, theme.accent, true);
    }

    /**
     * Standard content slide design.
     */
    private void createContentSlide(
            XSLFSlide slide,
            JsonNode data,
            int slideNumber,
            int totalSlides,
            PresentationTheme theme
    ) {

        String layout = data.path("layout").asText("BULLETS")
                .trim().toUpperCase();

        switch (layout) {
            case "TWO_COLUMN" ->
                    createTwoColumnSlide(slide, data, slideNumber, totalSlides, theme);
            case "PROCESS" ->
                    createProcessSlide(slide, data, slideNumber, totalSlides, theme);
            case "TIMELINE" ->
                    createTimelineSlide(slide, data, slideNumber, totalSlides, theme);
            case "COMPARISON" ->
                    createComparisonSlide(slide, data, slideNumber, totalSlides, theme);
            case "STATISTICS" ->
                    createStatisticsSlide(slide, data, slideNumber, totalSlides, theme);
            case "CHART" ->
                    createChartSlide(slide, data, slideNumber, totalSlides, theme);
            case "DIAGRAM" ->
                    createDiagramSlide(slide, data, slideNumber, totalSlides, theme);
            case "QUOTE" ->
                    createQuoteSlide(slide, data, slideNumber, totalSlides, theme);
            case "IMAGE_FOCUS" ->
                    createImageFocusSlide(slide, data, slideNumber, totalSlides, theme);
            case "CONCLUSION" ->
                    createConclusionSlide(slide, data, slideNumber, totalSlides, theme);
            default ->
                    createBulletSlide(slide, data, slideNumber, totalSlides, theme);
        }
    }

    private void addSlideHeader(
            XSLFSlide slide, JsonNode data, PresentationTheme theme
    ) {
        addRectangle(slide, 0, 0, 12, 540, theme.primary);
        addRectangle(slide, 55, 48, 65, 5, theme.accent);
        addText(slide, data.path("title").asText("Key Takeaways"),
                55, 75, 850, 65, 27, theme.text, true);

        String subtitle = data.path("subtitle").asText("");
        if (!subtitle.isBlank()) {
            addText(slide, subtitle, 58, 142, 820, 38, 13, theme.muted, false);
        }
    }

    private void addSlideFooter(
            XSLFSlide slide, int slideNumber, int totalSlides, PresentationTheme theme
    ) {
        addText(slide, "RUNFORGE", 58, 495, 250, 20, 10, theme.muted, true);
        addText(slide, slideNumber + " / " + totalSlides,
                820, 495, 80, 20, 10, theme.muted, false);
    }

    private void createBulletSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        addRectangle(slide, 55, 195, 850, 275, theme.surface);

        JsonNode bullets = data.path("bullets");
        if (bullets.isArray() && !bullets.isEmpty()) {
            int count = Math.min(bullets.size(), 5);
            double top = 220;
            double itemHeight = 220.0 / count;

            for (int i = 0; i < count; i++) {
                String bullet = bullets.get(i).asText("").trim();
                if (bullet.isBlank()) continue;
                addText(slide, "•", 82, top, 30, 42, 19, theme.accent, true);
                addText(slide, bullet, 120, top, 735, 48, 15, theme.text, false);
                top += itemHeight;
            }
        } else {
            addText(slide, "Content for this slide is being prepared.",
                    85, 260, 750, 55, 17, theme.muted, false);
        }
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createTwoColumnSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        addRectangle(slide, 55, 195, 410, 275, theme.surface);
        addRectangle(slide, 495, 195, 410, 275, theme.surface);

        addText(slide, data.path("leftTitle").asText("Key Points"),
                78, 215, 360, 35, 18, theme.accent, true);
        addText(slide, data.path("rightTitle").asText("More Details"),
                518, 215, 360, 35, 18, theme.accent, true);

        JsonNode left = data.path("leftBullets");
        JsonNode right = data.path("rightBullets");
        if (!left.isArray() || left.isEmpty()) left = firstHalf(data.path("bullets"));
        if (!right.isArray() || right.isEmpty()) right = secondHalf(data.path("bullets"));

        addBulletList(slide, left, 80, 265, 350, 175, theme);
        addBulletList(slide, right, 520, 265, 350, 175, theme);
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createComparisonSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        createTwoColumnSlide(slide, data, slideNumber, totalSlides, theme);
    }

    private JsonNode firstHalf(JsonNode bullets) {
        var result = mapper.createArrayNode();
        if (bullets != null && bullets.isArray()) {
            int limit = (bullets.size() + 1) / 2;
            for (int i = 0; i < limit; i++) result.add(bullets.get(i));
        }
        return result;
    }

    private JsonNode secondHalf(JsonNode bullets) {
        var result = mapper.createArrayNode();
        if (bullets != null && bullets.isArray()) {
            int start = (bullets.size() + 1) / 2;
            for (int i = start; i < bullets.size(); i++) result.add(bullets.get(i));
        }
        return result;
    }

    private void addBulletList(
            XSLFSlide slide, JsonNode items, double x, double y,
            double width, double height, PresentationTheme theme
    ) {
        if (items == null || !items.isArray() || items.isEmpty()) {
            addText(slide, "Add supporting points here.",
                    x, y, width, 45, 14, theme.muted, false);
            return;
        }

        int count = Math.min(items.size(), 4);
        double itemHeight = height / count;
        for (int i = 0; i < count; i++) {
            String value = items.get(i).asText("").trim();
            if (value.isBlank()) continue;
            double top = y + (i * itemHeight);
            addText(slide, "•", x, top, 20, 35, 16, theme.accent, true);
            addText(slide, value, x + 25, top, width - 25, 45,
                    13, theme.text, false);
        }
    }

    private JsonNode getVisualItems(JsonNode data) {
        JsonNode steps = data.path("steps");
        if (steps.isArray() && !steps.isEmpty()) return steps;
        return data.path("bullets");
    }

    private void createProcessSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        JsonNode items = getVisualItems(data);
        int count = items.isArray() ? Math.min(items.size(), 5) : 0;
        if (count == 0) {
            createBulletSlide(slide, data, slideNumber, totalSlides, theme);
            return;
        }

        double cardWidth = 155;
        double gap = 18;
        double totalWidth = count * cardWidth + (count - 1) * gap;
        double startX = (960 - totalWidth) / 2;

        for (int i = 0; i < count; i++) {
            double x = startX + i * (cardWidth + gap);
            addRectangle(slide, x, 235, cardWidth, 145, theme.surface);
            addRectangle(slide, x, 235, cardWidth, 6, theme.primary);
            addText(slide, String.valueOf(i + 1), x + 15, 255, 35, 35,
                    20, theme.accent, true);
            addText(slide, items.get(i).asText("Step " + (i + 1)),
                    x + 15, 300, cardWidth - 30, 65, 13, theme.text, true);
            if (i < count - 1) {
                addText(slide, "→", x + cardWidth, 285, gap, 40,
                        18, theme.accent, true);
            }
        }
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createTimelineSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        JsonNode items = getVisualItems(data);
        int count = items.isArray() ? Math.min(items.size(), 5) : 0;
        if (count == 0) {
            createBulletSlide(slide, data, slideNumber, totalSlides, theme);
            return;
        }

        double startX = 100;
        double gap = count > 1 ? 760.0 / (count - 1) : 0;
        addRectangle(slide, 100, 310, 760, 4, theme.primary);

        for (int i = 0; i < count; i++) {
            double x = startX + i * gap;
            addRectangle(slide, x - 9, 301, 22, 22, theme.accent);
            addText(slide, String.valueOf(i + 1), x - 8, 270, 25, 25,
                    12, theme.text, true);
            addText(slide, items.get(i).asText("Milestone " + (i + 1)),
                    x - 65, 345, 130, 75, 12, theme.text, true);
        }
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createDiagramSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        createProcessSlide(slide, data, slideNumber, totalSlides, theme);
    }

    private void createStatisticsSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        JsonNode chart = data.path("chart");
        JsonNode labels = chart.path("labels");
        JsonNode values = chart.path("values");
        int count = labels.isArray() && values.isArray()
                ? Math.min(Math.min(labels.size(), values.size()), 4) : 0;

        if (count == 0) {
            createBulletSlide(slide, data, slideNumber, totalSlides, theme);
            return;
        }

        double cardWidth = 190;
        double gap = 20;
        double totalWidth = count * cardWidth + (count - 1) * gap;
        double startX = (960 - totalWidth) / 2;

        for (int i = 0; i < count; i++) {
            double x = startX + i * (cardWidth + gap);
            addRectangle(slide, x, 235, cardWidth, 155, theme.surface);
            addText(slide, values.get(i).asText(""), x + 15, 260,
                    cardWidth - 30, 60, 29, theme.accent, true);
            addText(slide, labels.get(i).asText(""), x + 15, 330,
                    cardWidth - 30, 45, 13, theme.text, false);
        }
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createChartSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        JsonNode chart = data.path("chart");
        JsonNode labels = chart.path("labels");
        JsonNode values = chart.path("values");
        int count = labels.isArray() && values.isArray()
                ? Math.min(Math.min(labels.size(), values.size()), 6) : 0;

        if (count == 0) {
            createBulletSlide(slide, data, slideNumber, totalSlides, theme);
            return;
        }

        double max = 0;
        for (int i = 0; i < count; i++) {
            max = Math.max(max, values.get(i).asDouble(0));
        }
        if (max <= 0) {
            createBulletSlide(slide, data, slideNumber, totalSlides, theme);
            return;
        }

        addRectangle(slide, 95, 430, 770, 2, theme.muted);
        double slotWidth = 760.0 / count;
        for (int i = 0; i < count; i++) {
            double value = values.get(i).asDouble(0);
            double barHeight = Math.max(4, (value / max) * 190);
            double x = 110 + i * slotWidth + 25;
            addRectangle(slide, x, 430 - barHeight, 55, barHeight, theme.primary);
            addText(slide, formatNumber(value), x - 10,
                    405 - barHeight, 75, 25, 11, theme.text, true);
            addText(slide, labels.get(i).asText(""), x - 20, 440,
                    95, 35, 10, theme.muted, false);
        }
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private String formatNumber(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private void createQuoteSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        addRectangle(slide, 90, 205, 780, 245, theme.surface);
        String quote = data.path("quote").asText(
                data.path("subtitle").asText("A key message to remember.")
        );
        addText(slide, "“", 125, 220, 70, 80, 58, theme.accent, true);
        addText(slide, quote, 190, 270, 620, 115, 23, theme.text, true);
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createImageFocusSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        addRectangle(slide, 55, 195, 850, 275, theme.surface);
        addRectangle(slide, 85, 225, 360, 215, theme.primary);
        addText(slide, "VISUAL CONCEPT", 115, 250, 300, 30,
                13, theme.text, true);
        String description = data.path("visualDescription").asText(
                data.path("imagePrompt").asText("Visual asset suggested for this topic.")
        );
        addText(slide, description, 115, 300, 300, 105, 14, theme.text, false);
        addBulletList(slide, data.path("bullets"), 485, 235, 375, 190, theme);
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    private void createConclusionSlide(
            XSLFSlide slide, JsonNode data, int slideNumber,
            int totalSlides, PresentationTheme theme
    ) {
        addSlideHeader(slide, data, theme);
        addRectangle(slide, 75, 205, 810, 245, theme.surface);
        addText(slide, data.path("subtitle").asText("Thank you"),
                110, 235, 740, 55, 25, theme.accent, true);
        addBulletList(slide, data.path("bullets"), 115, 310, 700, 115, theme);
        addSlideFooter(slide, slideNumber, totalSlides, theme);
    }

    /**
     * Adds a formatted text box. Large bold text uses the family's heading
     * font, everything else uses its body font.
     */
    private void addText(
            XSLFSlide slide,
            String text,
            double x,
            double y,
            double width,
            double height,
            double fontSize,
            Color color,
            boolean bold
    ) {

        XSLFTextBox textBox = slide.createTextBox();

        textBox.setAnchor(
                new Rectangle((int) x, (int) y, (int) width, (int) height)
        );

        textBox.setWordWrap(true);
        textBox.clearText();

        XSLFTextParagraph paragraph = textBox.addNewTextParagraph();
        XSLFTextRun run = paragraph.addNewTextRun();

        run.setText(text);
        run.setFontFamily(bold && fontSize >= 20 ? headingFont : bodyFont);
        run.setFontSize(fontSize);
        run.setFontColor(color);
        run.setBold(bold);
    }

    /**
     * Adds a filled rectangle.
     */
    private void addRectangle(
            XSLFSlide slide,
            double x,
            double y,
            double width,
            double height,
            Color color
    ) {

        XSLFAutoShape shape = slide.createAutoShape();

        shape.setShapeType(ShapeType.RECT);

        shape.setAnchor(
                new Rectangle((int) x, (int) y, (int) width, (int) height)
        );

        shape.setFillColor(color);
        shape.setLineColor(color);
    }
}
