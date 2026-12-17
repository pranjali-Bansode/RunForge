
package com.runforge.backend.presentation;

import org.apache.poi.sl.usermodel.ShapeType;
import org.apache.poi.sl.usermodel.PictureData;
import org.apache.poi.sl.usermodel.Insets2D;
import org.apache.poi.sl.usermodel.LineDecoration.DecorationShape;
import org.apache.poi.xslf.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.geom.Point2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Collections;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * Phase 4 renderer.
 *
 * Features:
 * - Topic-aware visual themes.
 * - All 12 validated slide layouts.
 * - Real image embedding for image-led and selected supporting layouts.
 * - Safe image validation and proportional cropping.
 * - Existing render(DeckSpec) API remains compatible.
 *
 * Image map:
 * Map key   = zero-based slide index.
 * Map value = downloaded image bytes.
 */
public final class DeckRenderer {

    private static final Logger log = LoggerFactory.getLogger(DeckRenderer.class);

    private static final double W = 960;
    private static final double H = 540;

    private static final double LEFT = 64;
    private static final double RIGHT = 896;

    private static final int MAX_IMAGE_BYTES = 12 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 8000;

    private static final int IMAGE_X = 82;
    private static final int IMAGE_Y = 222;
    private static final int IMAGE_W = 480;
    private static final int IMAGE_H = 222;

    private final DesignFamily family;

    private final Color bg;
    private final Color surface;
    private final Color primary;
    private final Color accent;
    private final Color ink;
    private final Color muted;

    private final String headingFont;
    private final String bodyFont;

    public DeckRenderer(DesignFamily family) {
        this(family, null);
    }

    private DeckRenderer(DesignFamily family, String topic) {

        this.family = family == null
                ? DesignFamily.CORPORATE
                : family;

        DesignFamily.Palette p = topic == null
                ? this.family.palette()
                : this.family.paletteForTopic(topic);

        bg = color(p.background());
        surface = color(p.surface());
        primary = color(p.primary());
        accent = color(p.accent());
        ink = color(p.text());
        muted = color(p.muted());

        headingFont = this.family.headingFont();
        bodyFont = this.family.bodyFont();
    }

    // ---------------------------------------------------------
    // PUBLIC RENDER METHODS
    // ---------------------------------------------------------

    /**
     * Backward-compatible renderer.
     * Existing callers can continue using render(deck).
     */
    public byte[] render(DeckSpec deck) throws Exception {
        return render(deck, Collections.emptyMap());
    }

    /**
     * Image-enabled renderer.
     *
     * @param deck validated presentation specification
     * @param slideImages image bytes keyed by zero-based slide index
     */
    public byte[] render(
            DeckSpec deck,
            Map<Integer, byte[]> slideImages
    ) throws Exception {

        Map<Integer, ImageAsset> assets = new LinkedHashMap<>();
        if (slideImages != null) {
            slideImages.forEach((index, bytes) -> assets.put(index,
                    new ImageAsset(bytes, "", "", "", "", "")));
        }
        return renderWithImageAssets(deck, assets);
    }

    /** Renders with optional images and Commons attribution metadata. */
    public byte[] renderWithImageAssets(
            DeckSpec deck,
            Map<Integer, ImageAsset> slideImages
    ) throws Exception {

        if (deck == null || deck.slides() == null || deck.slides().isEmpty()) {
            throw new IllegalStateException("No slides were generated");
        }

        StringBuilder topic = new StringBuilder();

        if (!blank(deck.title())) {
            topic.append(deck.title()).append(" ");
        }

        if (!blank(deck.designReason())) {
            topic.append(deck.designReason()).append(" ");
        }

        for (SlideSpec slide : deck.slides()) {

            if (slide == null) {
                continue;
            }

            if (!blank(slide.title())) {
                topic.append(slide.title()).append(" ");
            }

            if (!blank(slide.subtitle())) {
                topic.append(slide.subtitle()).append(" ");
            }

            if (!blank(slide.purpose())) {
                topic.append(slide.purpose()).append(" ");
            }

            if (!blank(slide.keyMessage())) {
                topic.append(slide.keyMessage()).append(" ");
            }

            if (!blank(slide.visualDescription())) {
                topic.append(slide.visualDescription()).append(" ");
            }

            if (!blank(slide.imagePrompt())) {
                topic.append(slide.imagePrompt()).append(" ");
            }
        }

        DeckRenderer themedRenderer =
                new DeckRenderer(family, topic.toString());

        log.info("Rendering {} slides with {} retrieved image assets",
                deck.slides().size(), slideImages == null ? 0 : slideImages.size());

        return themedRenderer.renderResolved(
                deck,
                slideImages == null
                        ? Collections.emptyMap()
                        : slideImages
        );
    }

    // ---------------------------------------------------------
    // MAIN PPTX RENDERER
    // ---------------------------------------------------------

    private byte[] renderResolved(
            DeckSpec deck,
            Map<Integer, ImageAsset> slideImages
    ) throws Exception {

        try (
                XMLSlideShow ppt = new XMLSlideShow();
                ByteArrayOutputStream out = new ByteArrayOutputStream()
        ) {

            ppt.setPageSize(new Dimension((int) W, (int) H));

            for (int i = 0; i < deck.slides().size(); i++) {

                SlideSpec spec = deck.slides().get(i);

                if (spec == null) {
                    continue;
                }

                XSLFSlide slide = ppt.createSlide();

                slide.getBackground().setFillColor(bg);

                decorateBackground(slide, i);

                if (spec.layout() == SlideLayout.TITLE || i == 0) {

                    title(slide, deck.title(), spec, imageBytes(slideImages.get(i)));
                    if (slideImages.get(i) != null) {
                        footer(slide, i + 1, deck.slides().size(), slideImages.get(i));
                    }

                } else {

                    header(slide, spec);

                    switch (spec.layout()) {

                        case BULLETS ->
                                bullets(slide, spec, imageBytes(slideImages.get(i)));

                        case TWO_COLUMN ->
                                twoColumn(slide, spec, false, imageBytes(slideImages.get(i)));

                        case COMPARISON ->
                                twoColumn(slide, spec, true, imageBytes(slideImages.get(i)));

                        case IMAGE_FOCUS ->
                                imageFocus(
                                        slide,
                                        spec,
                                        imageBytes(slideImages.get(i))
                                );

                        case TIMELINE ->
                                timeline(slide, spec);

                        case PROCESS ->
                                process(slide, spec, imageBytes(slideImages.get(i)));

                        case DIAGRAM ->
                                diagram(slide, spec);

                        case STATISTICS ->
                                statistics(slide, spec);

                        case CHART ->
                                chart(slide, spec);

                        case QUOTE ->
                                quote(slide, spec);

                        case CONCLUSION ->
                                conclusion(slide, spec, imageBytes(slideImages.get(i)));

                        default ->
                                bullets(slide, spec);
                    }

                    footer(slide, i + 1, deck.slides().size(), slideImages.get(i));
                }

                long insertedImages = slide.getShapes().stream()
                        .filter(XSLFPictureShape.class::isInstance)
                        .count();
                if (insertedImages > 0) {
                    log.info("Rendered slide {} '{}' with {} embedded image(s)",
                            i + 1, spec.title(), insertedImages);
                }
            }

            long totalImages = ppt.getSlides().stream()
                    .flatMap(slide -> slide.getShapes().stream())
                    .filter(XSLFPictureShape.class::isInstance)
                    .count();
            log.info("Presentation render completed: {} slides, {} embedded images",
                    ppt.getSlides().size(), totalImages);

            ppt.write(out);

            return out.toByteArray();
        }
    }

    // ---------------------------------------------------------
    // BACKGROUND AND FRAME
    // ---------------------------------------------------------

    private void decorateBackground(XSLFSlide s, int index) {

        switch (family.backgroundStyle()) {

            case GRADIENT_GLOW -> {

                rect(s, 0, 0, 15, H, primary);

                rect(
                        s,
                        790,
                        -70,
                        250,
                        250,
                        alpha(accent, 28)
                );

                rect(
                        s,
                        820,
                        385,
                        180,
                        180,
                        alpha(primary, 30)
                );

                if (index % 2 == 1) {
                    rect(s, 715, 0, 2, 110, alpha(accent, 70));
                    rect(s, 715, 108, 115, 2, alpha(accent, 70));
                }
            }

            case TERMINAL_GRID -> {

                rect(s, 0, 0, W, 2, primary);

                for (int x = 30; x < W; x += 40) {
                    rect(s, x, 0, 1, H, new Color(70, 140, 110, 24));
                }

                for (int y = 25; y < H; y += 40) {
                    rect(s, 0, y, W, 1, new Color(70, 140, 110, 24));
                }
            }

            case GRAPH_PAPER -> {

                for (int x = 20; x < W; x += 32) {
                    rect(s, x, 0, 1, H, new Color(30, 90, 140, 18));
                }

                for (int y = 20; y < H; y += 32) {
                    rect(s, 0, y, W, 1, new Color(30, 90, 140, 18));
                }

                rect(s, 0, 0, 10, H, primary);
            }

            case PAPER -> {

                rect(s, 0, 0, W, 9, primary);

                rect(
                        s,
                        40,
                        25,
                        2,
                        480,
                        alpha(primary, 50)
                );
            }

            case BOLD_BLOCKS -> {

                rect(s, 0, 0, 18, H, primary);

                rect(s, 830, 0, 130, 14, accent);

                if (index % 2 == 1) {
                    rect(s, 830, 14, 130, 3, alpha(primary, 80));
                }
            }

            case FLAT_CLEAN ->
                    rect(s, 0, 0, W, 7, primary);

            case WHITESPACE ->
                    rect(s, 0, 0, 6, H, primary);
        }
    }

    private void title(XSLFSlide s, String deckTitle, SlideSpec d, byte[] imageBytes) {
        String t = blank(d.title()) ? deckTitle : d.title();
        boolean dark = family.isDark();
        boolean withImage = imageBytes != null && imageBytes.length > 0;

        rect(s, LEFT, 92, 76, 6, accent);
        text(s, family.displayName().toUpperCase(Locale.ROOT),
                LEFT, 58, 620, 22, 11, primary, true);

        if (family == DesignFamily.FUTURISTIC_TECH
                || family == DesignFamily.CYBERSECURITY) {
            dot(s, 744, 132, 112, alpha(primary, 42));
            dot(s, 774, 162, 54, alpha(accent, 92));
            rect(s, 704, 310, 160, 3, alpha(accent, 130));
        } else if (family == DesignFamily.CREATIVE) {
            dot(s, 742, 118, 142, alpha(accent, 75));
            dot(s, 785, 160, 62, bg);
            rect(s, 728, 310, 132, 9, primary);
        } else if (family == DesignFamily.ACADEMIC) {
            rect(s, LEFT, 121, 3, 260, alpha(primary, 125));
            rect(s, 82, 389, 220, 2, alpha(accent, 170));
        } else if (family == DesignFamily.MINIMAL) {
            rect(s, 790, 126, 2, 260, alpha(primary, 80));
        } else if (family == DesignFamily.SCIENTIFIC) {
            for (int i = 0; i < 5; i++) {
                rect(s, 735 + i * 24, 142, 2, 188 + (i % 2) * 35,
                        alpha(accent, 50 + i * 18));
            }
        } else {
            rect(s, 744, 132, 112, 112, alpha(primary, 55));
            rect(s, 770, 158, 60, 60, alpha(accent, 110));
        }

        if (withImage) {
            try {
                addCoverImage(s, imageBytes, 642, 170, 256, 216);
            } catch (Exception ex) {
                log.warn("Could not embed title image on slide '{}': {}",
                        d.title(), ex.getClass().getSimpleName());
                withImage = false;
            }
        }

        text(s, t, LEFT, 155, withImage ? 520 : (family == DesignFamily.MINIMAL ? 700 : 770),
                135, 40, ink, true);

        if (!blank(d.subtitle())) {
            text(s, d.subtitle(), LEFT + 2, 310, withImage ? 500 : 690, 62, 18,
                    dark ? tint(ink, 0.04) : muted, false);
        }

        text(s, "PRESENTATION / RUNFORGE", LEFT + 2, withImage ? 438 : 455, 550, 22,
                10, accent, true);
    }

    private void header(XSLFSlide s, SlideSpec d) {
        if (!blank(d.purpose())) {
            text(s, compact(d.purpose(), 100).toUpperCase(Locale.ROOT),
                    LEFT, 21, 830, 17, 9, accent, true);
        }
        rect(s, LEFT, 43, 48, 4, accent);
        text(s, d.title(), LEFT, 50, 832, 48, 25, ink, true);
        if (!blank(d.subtitle())) {
            text(s, d.subtitle(), LEFT + 2, 99, 820, 25, 12, muted, false);
        }
        if (!blank(d.keyMessage())
                && d.layout() != SlideLayout.CONCLUSION
                && d.layout() != SlideLayout.QUOTE) {
            rect(s, LEFT, 135, 3, 30, accent);
            text(s, compact(d.keyMessage(), 150), LEFT + 12, 132,
                    810, 36, 12, ink, true);
        }
    }

    private void footer(XSLFSlide s, int n, int total) {

        footer(s, n, total, null);
    }

    private void footer(XSLFSlide s, int n, int total, ImageAsset asset) {

        rect(s, LEFT, 492, 832, 1, alpha(muted, 85));
        dot(s, LEFT, 503, 7, accent);

        text(
                s,
                "RUNFORGE  /  " + family.displayName().toUpperCase(Locale.ROOT),
                LEFT + 12,
                500,
                520,
                20,
                9,
                muted,
                true
        );

        text(
                s,
                String.format("%02d / %02d", n, total),
                818,
                500,
                78,
                20,
                9,
                muted,
                false
        );

        if (asset != null && (!blank(asset.title()) || !blank(asset.author())
                || !blank(asset.license()) || !blank(asset.sourceUrl()))) {
            XSLFTextBox box = s.createTextBox();
            box.setAnchor(new Rectangle((int) LEFT + 12, 476, 700, 13));
            box.setInsets(new Insets2D(0, 0, 0, 0));
            XSLFTextParagraph paragraph = box.addNewTextParagraph();
            addAttributionRun(paragraph, "Image: ", "");
            if (!blank(asset.title())) {
                addAttributionRun(paragraph, compact(asset.title(), 52), asset.sourceUrl());
            } else if (!blank(asset.sourceUrl())) {
                addAttributionRun(paragraph, "Wikimedia Commons source", asset.sourceUrl());
            }
            if (!blank(asset.author())) {
                addAttributionRun(paragraph, " · " + compact(asset.author(), 34), "");
            }
            if (!blank(asset.license())) {
                addAttributionRun(paragraph, " · " + compact(asset.license(), 24), asset.licenseUrl());
            }
            box.setLineColor(new Color(0, 0, 0, 0));
            box.setFillColor(new Color(0, 0, 0, 0));
        }
    }

    private void addAttributionRun(XSLFTextParagraph paragraph, String value, String url) {
        XSLFTextRun run = paragraph.addNewTextRun();
        run.setText(value);
        run.setFontFamily(bodyFont);
        run.setFontSize(7.0);
        run.setFontColor(muted);
        if (!blank(url)) {
            try { run.createHyperlink().setAddress(url); }
            catch (RuntimeException ignored) { /* Visible attribution remains available. */ }
        }
    }

    // ---------------------------------------------------------
    // BULLET LAYOUT
    // ---------------------------------------------------------

    private void bullets(XSLFSlide s, SlideSpec d) {

        bullets(s, d, null);
    }

    private void bullets(XSLFSlide s, SlideSpec d, byte[] imageBytes) {

        List<String> items = safe(d.bullets());

        if (items.isEmpty()) {
            text(
                    s,
                    "No supporting points supplied.",
                    100,
                    230,
                    740,
                    50,
                    16,
                    muted,
                    false
            );
            return;
        }

        boolean withImage = imageBytes != null && imageBytes.length > 0;
        if (withImage) {
            try { addCoverImage(s, imageBytes, 716, 221, 170, 205); }
            catch (Exception ex) {
                log.warn("Could not embed supporting image on slide '{}': {}",
                        d.title(), ex.getClass().getSimpleName());
                withImage = false;
            }
        }
        int n = Math.min(items.size(), 5);
        double startY = n <= 3 ? 205 : 190;
        double available = n <= 3 ? 248 : 275;
        double rowHeight = available / n;

        for (int i = 0; i < n; i++) {
            double y = startY + i * rowHeight;
            double marker = n <= 3 ? 18 : 10;
            dot(s, LEFT + 8, y + 11, marker, i == 0 ? accent : primary);
            text(s, String.format("%02d", i + 1), LEFT + 42, y + 2,
                    44, 27, 10, accent, true);
            text(s, items.get(i), LEFT + 92, y, withImage ? 540 : 730, rowHeight - 4,
                    n <= 3 ? 17 : 14, ink, i == 0);
            if (i < n - 1) {
                rect(s, LEFT + 42, y + rowHeight - 1, withImage ? 590 : 780, 1,
                        alpha(muted, 48));
            }
        }
    }

    // ---------------------------------------------------------
    // TWO COLUMN AND COMPARISON
    // ---------------------------------------------------------

    private void twoColumn(
            XSLFSlide s,
            SlideSpec d,
            boolean comparison
    ) {

        twoColumn(s, d, comparison, null);
    }

    private void twoColumn(
            XSLFSlide s,
            SlideSpec d,
            boolean comparison,
            byte[] imageBytes
    ) {

        double y = 190;
        double h = 275;

        Color leftColor = comparison
                ? tint(primary, 0.12)
                : surface;

        Color rightColor = comparison
                ? tint(accent, 0.12)
                : surface;

        card(s, 66, y, 397, h, leftColor);

        card(s, 497, y, 397, h, rightColor);

        boolean withImage = imageBytes != null && imageBytes.length > 0;
        if (withImage) {
            try {
                addCoverImage(s, imageBytes, 756, 211, 108, 68);
            } catch (Exception ex) {
                log.warn("Could not embed supporting image on slide '{}': {}",
                        d.title(), ex.getClass().getSimpleName());
                withImage = false;
            }
        }

        text(
                s,
                blank(d.leftTitle())
                        ? (comparison ? "OPTION A" : "KEY CONCEPTS")
                        : d.leftTitle(),
                90,
                y + 20,
                345,
                35,
                18,
                primary,
                true
        );

        text(
                s,
                blank(d.rightTitle())
                        ? (comparison ? "OPTION B" : "DETAILS")
                        : d.rightTitle(),
                521,
                y + 20,
                withImage ? 218 : 345,
                35,
                18,
                accent,
                true
        );

        List<String> left = safe(d.leftBullets());
        List<String> right = safe(d.rightBullets());

        if (left.isEmpty() && right.isEmpty() && !safe(d.bullets()).isEmpty()) {

            List<String> all = safe(d.bullets());

            int split = (all.size() + 1) / 2;

            left = all.subList(0, split);
            right = all.subList(split, all.size());
        }

        bulletColumn(s, left, 91, y + 72, 340, 180);

        bulletColumn(s, right, 522, y + (withImage ? 100 : 72), 340,
                withImage ? 150 : 180);

        if (comparison) {
            pill(s, "VS", 462, 300, 36, 36, accent, bg);
        }
    }

    private void bulletColumn(
            XSLFSlide s,
            List<String> values,
            double x,
            double y,
            double w,
            double h
    ) {

        if (values == null || values.isEmpty()) {
            return;
        }

        int n = Math.min(values.size(), 5);

        double step = h / n;

        for (int i = 0; i < n; i++) {

            dot(s, x, y + i * step + 10, 7, accent);

            text(
                    s,
                    values.get(i),
                    x + 20,
                    y + i * step,
                    w - 22,
                    Math.min(42, step - 2),
                    13,
                    ink,
                    false
            );
        }
    }

    // ---------------------------------------------------------
    // PROCESS AND TIMELINE
    // ---------------------------------------------------------

    private void process(XSLFSlide s, SlideSpec d) {
        process(s, d, null);
    }

    private void process(XSLFSlide s, SlideSpec d, byte[] imageBytes) {

        List<String> items = !safe(d.steps()).isEmpty()
                ? safe(d.steps())
                : safe(d.bullets());

        if (items.isEmpty()) {
            return;
        }

        int n = Math.min(items.size(), 5);
        boolean twoRows = n >= 5;
        int columns = twoRows ? 3 : n;
        double gap = 24;
        double cw = Math.min(250, (800 - (columns - 1) * gap) / columns);
        double ch = twoRows ? 126 : 158;
        double rowGap = 25;
        double totalHeight = twoRows ? ch * 2 + rowGap : ch;
        double firstY = 307 - totalHeight / 2;

        for (int i = 0; i < n; i++) {
            int row = twoRows ? (i < 3 ? 0 : 1) : 0;
            int col = twoRows ? (row == 0 ? i : i - 3) : i;
            int rowColumns = twoRows && row == 1 ? 2 : columns;
            double rowWidth = rowColumns * cw + (rowColumns - 1) * gap;
            double start = (W - rowWidth) / 2;
            double x = start + col * (cw + gap);
            double y = firstY + row * (ch + rowGap);
            Rectangle parent = new Rectangle((int)x, (int)y, (int)cw, (int)ch);

            Color firstFill = tint(primary, family.isDark() ? 0.52 : 0.90);
            Color fill = i == 0 ? firstFill : surface;
            card(s, x, y, cw, ch, fill);

            boolean imageOnThisCard = i == 0 && imageBytes != null && imageBytes.length > 0;
            if (imageOnThisCard) {
                try { addCoverImage(s, imageBytes, parent.x + parent.width - 78, parent.y + 12, 62, 48); }
                catch (Exception ex) {
                    log.warn("Could not embed process image on slide '{}': {}", d.title(), ex.getClass().getSimpleName());
                    imageOnThisCard = false;
                }
            }

            double badgeX = parent.x + 18;
            double badgeY = parent.y + 14;
            pill(s, String.format("%02d", i + 1), badgeX, badgeY, 42, 32, primary, Color.WHITE);

            double textX = parent.x + 18;
            double textY = parent.y + 57;
            double textW = parent.width - 36 - (imageOnThisCard ? 70 : 0);
            double textH = parent.height - 69;
            String label = fitProcessLabel(items.get(i), textW, textH, twoRows ? 13 : 15);
            textInBox(s, label, textX, textY, textW, textH,
                    twoRows ? 13 : 15, inkFor(fill), true, false, 2, 3, 2, 3);

            if (!twoRows && i < n - 1) {
                double nextX = start + (i + 1) * (cw + gap);
                arrow(s, parent.getMaxX() + 4, parent.y + parent.height / 2,
                        nextX - 5, parent.y + parent.height / 2, accent, 2);
            } else if (twoRows && row == 0 && col < 2) {
                arrow(s, parent.getMaxX() + 4, parent.y + ch / 2,
                        parent.getMaxX() + gap - 4, parent.y + ch / 2, accent, 2);
            }
        }
    }

    private void timeline(XSLFSlide s, SlideSpec d) {
        List<SlideSpec.TimelineMilestone> milestones = safe(d.milestones());
        List<String> steps = !safe(d.steps()).isEmpty()
                ? safe(d.steps()) : safe(d.bullets());
        int n = Math.min(milestones.isEmpty() ? steps.size() : milestones.size(), 6);
        if (n == 0) {
            return;
        }

        double x0 = 112;
        double x1 = 848;
        double axisY = 310;
        line(s, x0, axisY, x1, axisY, alpha(primary, 175), 3);

        for (int i = 0; i < n; i++) {
            double x = n == 1
                    ? (x0 + x1) / 2
                    : x0 + (x1 - x0) * i / (n - 1);
            SlideSpec.TimelineMilestone milestone = milestones.isEmpty()
                    ? null : milestones.get(i);
            String date = milestone == null ? "" : milestone.date();
            String label = milestone == null ? steps.get(i) : milestone.title();
            String description = milestone == null ? "" : milestone.description();
            double textX = Math.max(LEFT, Math.min(RIGHT - 132, x - 66));
            boolean above = i % 2 == 0;

            dot(s, x - 9, axisY - 9, 18, accent);
            if (above) {
                line(s, x, axisY - 10, x, 276, primary, 1.5);
                text(s, date.isBlank() ? String.format("%02d", i + 1) : date,
                        textX, 188, 132, 19, 10, accent, true);
                text(s, label, textX, 208, 132, 36, 13, ink, true);
                text(s, description, textX, 244, 132, 42, 10, muted, false);
            } else {
                line(s, x, axisY + 10, x, 345, primary, 1.5);
                text(s, label, textX, 350, 132, 34, 13, ink, true);
                text(s, date.isBlank() ? String.format("%02d", i + 1) : date,
                        textX, 386, 132, 18, 10, accent, true);
                text(s, description, textX, 405, 132, 48, 10, muted, false);
            }
        }
    }

    // ---------------------------------------------------------
    // DIAGRAM
    // ---------------------------------------------------------

    private void diagram(XSLFSlide s, SlideSpec d) {
        List<SlideSpec.DiagramNode> nodes = safe(d.nodes());
        if (nodes.isEmpty()) {
            if (!safe(d.steps()).isEmpty()) {
                process(s, d);
            } else {
                bullets(s, d);
            }
            return;
        }

        List<SlideSpec.DiagramEdge> edges = validDiagramEdges(nodes, d.edges());
        Map<String, Rectangle> boxes = diagramPositions(nodes, edges);

        // Draw only the relationships declared in the validated slide data.
        // Connectors are placed before nodes so they remain behind the node cards.
        for (SlideSpec.DiagramEdge edge : edges) {
            Rectangle source = boxes.get(edge.from());
            Rectangle target = boxes.get(edge.to());
            if (source == null || target == null) {
                continue;
            }
            Point2D.Double[] endpoints = clippedEndpoints(source, target);
            arrow(s, endpoints[0].x, endpoints[0].y,
                    endpoints[1].x, endpoints[1].y, accent, 2);
            if (!blank(edge.label())) {
                double midX = (endpoints[0].x + endpoints[1].x) / 2;
                double midY = (endpoints[0].y + endpoints[1].y) / 2;
                double labelWidth = Math.min(124, Math.max(66, edge.label().length() * 6.5));
                rect(s, midX - labelWidth / 2, midY - 15,
                        labelWidth, 27, bg);
                text(s, compact(edge.label(), 24), midX - labelWidth / 2 + 3,
                        midY - 13, labelWidth - 6, 23, 9, muted, true);
            }
        }

        int limit = Math.min(nodes.size(), 7);
        for (int i = 0; i < limit; i++) {
            SlideSpec.DiagramNode node = nodes.get(i);
            Rectangle box = boxes.get(node.id());
            if (box == null) {
                continue;
            }
            card(s, box.x, box.y, box.width, box.height,
                    tint(surface, family.isDark() ? 0.05 : 0.12));
            dot(s, box.x + 12, box.y + 13, 8, i % 2 == 0 ? accent : primary);
            text(s, node.label(), box.x + 26, box.y + 5,
                    box.width - 34, box.height - 10, 12, ink, true);
        }
    }

    private List<SlideSpec.DiagramEdge> validDiagramEdges(
            List<SlideSpec.DiagramNode> nodes,
            List<SlideSpec.DiagramEdge> requestedEdges
    ) {
        Set<String> nodeIds = new HashSet<>();
        nodes.stream().limit(7).forEach(node -> nodeIds.add(node.id()));
        Set<String> seen = new HashSet<>();
        List<SlideSpec.DiagramEdge> edges = new ArrayList<>();
        for (SlideSpec.DiagramEdge edge : safe(requestedEdges)) {
            if (edge == null || !nodeIds.contains(edge.from())
                    || !nodeIds.contains(edge.to()) || edge.from().equals(edge.to())) {
                continue;
            }
            if (seen.add(edge.from() + "->" + edge.to())) {
                edges.add(edge);
            }
            if (edges.size() >= 14) {
                break;
            }
        }
        return edges;
    }

    private Map<String, Rectangle> diagramPositions(
            List<SlideSpec.DiagramNode> nodes,
            List<SlideSpec.DiagramEdge> edges
    ) {
        List<SlideSpec.DiagramNode> visibleNodes = nodes.stream().limit(7).toList();
        Map<String, Integer> depth = new HashMap<>();
        Map<String, Integer> incoming = new HashMap<>();
        visibleNodes.forEach(node -> {
            depth.put(node.id(), -1);
            incoming.put(node.id(), 0);
        });
        for (SlideSpec.DiagramEdge edge : edges) {
            incoming.computeIfPresent(edge.to(), (ignored, value) -> value + 1);
        }
        incoming.forEach((id, count) -> {
            if (count == 0) {
                depth.put(id, 0);
            }
        });

        boolean changed = false;
        for (int pass = 0; pass < visibleNodes.size(); pass++) {
            changed = false;
            for (SlideSpec.DiagramEdge edge : edges) {
                int sourceDepth = depth.getOrDefault(edge.from(), -1);
                if (sourceDepth >= 0 && sourceDepth + 1 > depth.getOrDefault(edge.to(), -1)) {
                    depth.put(edge.to(), sourceDepth + 1);
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        boolean cyclic = changed;
        int maxDepth = depth.values().stream().mapToInt(Integer::intValue).max().orElse(-1);

        Map<String, Integer> layers = new LinkedHashMap<>();
        if (!cyclic && maxDepth >= 0) {
            for (SlideSpec.DiagramNode node : visibleNodes) {
                int value = depth.getOrDefault(node.id(), -1);
                int layer = value < 0 ? 0 : (int) Math.round(value * 3.0 / Math.max(1, maxDepth));
                layers.put(node.id(), layer);
            }
            long largestLayer = layers.values().stream()
                    .collect(java.util.stream.Collectors.groupingBy(v -> v,
                            java.util.stream.Collectors.counting()))
                    .values().stream().mapToLong(Long::longValue).max().orElse(0);
            if (largestLayer > 3) {
                layers.clear();
            }
        }

        Map<String, Rectangle> boxes = new LinkedHashMap<>();
        if (!layers.isEmpty()) {
            int maxLayer = layers.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            Map<Integer, List<SlideSpec.DiagramNode>> byLayer = new LinkedHashMap<>();
            for (SlideSpec.DiagramNode node : visibleNodes) {
                byLayer.computeIfAbsent(layers.get(node.id()), ignored -> new ArrayList<>())
                        .add(node);
            }
            int boxWidth = maxLayer == 0 ? 190 : 164;
            int boxHeight = 62;
            for (Map.Entry<Integer, List<SlideSpec.DiagramNode>> entry : byLayer.entrySet()) {
                double centerX = maxLayer == 0
                        ? W / 2
                        : 150 + entry.getKey() * (660.0 / maxLayer);
                List<SlideSpec.DiagramNode> layerNodes = entry.getValue();
                double top = 212;
                double span = 206;
                for (int i = 0; i < layerNodes.size(); i++) {
                    double centerY = layerNodes.size() == 1
                            ? 315
                            : top + span * i / (layerNodes.size() - 1);
                    boxes.put(layerNodes.get(i).id(), new Rectangle(
                            (int) Math.round(centerX - boxWidth / 2.0),
                            (int) Math.round(centerY - boxHeight / 2.0),
                            boxWidth,
                            boxHeight));
                }
            }
        } else {
            int columns = Math.min(3, visibleNodes.size());
            int rows = (int) Math.ceil(visibleNodes.size() / (double) columns);
            int boxWidth = columns == 1 ? 230 : 190;
            int boxHeight = 62;
            double gapX = columns == 1 ? 0 : 285;
            double startX = (W - ((columns - 1) * gapX)) / 2;
            double gapY = rows == 1 ? 0 : Math.min(100, 200.0 / (rows - 1));
            double startY = rows == 1 ? 315 : 215;
            for (int i = 0; i < visibleNodes.size(); i++) {
                int row = i / columns;
                int column = i % columns;
                boxes.put(visibleNodes.get(i).id(), new Rectangle(
                        (int) Math.round(startX + column * gapX - boxWidth / 2.0),
                        (int) Math.round(startY + row * gapY - boxHeight / 2.0),
                        boxWidth,
                        boxHeight));
            }
        }
        return boxes;
    }

    private Point2D.Double[] clippedEndpoints(Rectangle source, Rectangle target) {
        double sx = source.getCenterX();
        double sy = source.getCenterY();
        double tx = target.getCenterX();
        double ty = target.getCenterY();
        double dx = tx - sx;
        double dy = ty - sy;
        if (Math.abs(dx) + Math.abs(dy) < 1) {
            return new Point2D.Double[]{new Point2D.Double(sx, sy), new Point2D.Double(tx + 1, ty)};
        }
        double sourceScale = Math.min(
                dx == 0 ? Double.POSITIVE_INFINITY : source.width / 2.0 / Math.abs(dx),
                dy == 0 ? Double.POSITIVE_INFINITY : source.height / 2.0 / Math.abs(dy));
        double targetScale = Math.min(
                dx == 0 ? Double.POSITIVE_INFINITY : target.width / 2.0 / Math.abs(dx),
                dy == 0 ? Double.POSITIVE_INFINITY : target.height / 2.0 / Math.abs(dy));
        return new Point2D.Double[]{
                new Point2D.Double(sx + dx * sourceScale, sy + dy * sourceScale),
                new Point2D.Double(tx - dx * targetScale, ty - dy * targetScale)
        };
    }

    // ---------------------------------------------------------
    // STATISTICS
    // ---------------------------------------------------------

    private void statistics(XSLFSlide s, SlideSpec d) {

        List<SlideSpec.StatItem> stats = safe(d.stats());

        if (stats.isEmpty()) {
            bullets(s, d);
            return;
        }

        int n = Math.min(stats.size(), 4);

        double cw = 188;
        double gap = 22;

        double total = n * cw + (n - 1) * gap;

        double x0 = (W - total) / 2;

        for (int i = 0; i < n; i++) {

            double x = x0 + i * (cw + gap);

            card(s, x, 225, cw, 180);

            text(
                    s,
                    stats.get(i).value(),
                    x + 14,
                    255,
                    cw - 28,
                    62,
                    31,
                    i % 2 == 0 ? primary : accent,
                    true
            );

            rect(s, x + 15, 330, 42, 4, accent);

            text(
                    s,
                    stats.get(i).label(),
                    x + 15,
                    348,
                    cw - 30,
                    42,
                    13,
                    ink,
                    false
            );
        }
    }

    // ---------------------------------------------------------
    // CHARTS
    // ---------------------------------------------------------

    private void chart(XSLFSlide s, SlideSpec d) throws Exception {

        SlideSpec.ChartSpec c = d.chart();

        if (c == null
                || safe(c.values()).isEmpty()
                || safe(c.labels()).isEmpty()) {

            bullets(s, d);
            return;
        }

        int n = Math.min(
                Math.min(c.labels().size(), c.values().size()),
                8
        );

        String type = c.type() == null
                ? "BAR"
                : c.type().toUpperCase(Locale.ROOT);

        if (!blank(c.title())) {
            text(s, c.title(), LEFT, 177, 680, 24, 12, primary, true);
        }

        if (type.equals("PIE") || type.equals("DOUGHNUT")) {

            addPieImage(s, c, n, type.equals("DOUGHNUT"));

        } else if (type.equals("LINE")) {

            lineChart(s, c, n);

        } else {

            barChart(s, c, n);
        }

        if (!blank(c.unit())) {
            text(
                    s,
                    "UNIT: " + c.unit(),
                    740,
                    450,
                    140,
                    20,
                    9,
                    muted,
                    true
            );
        }
    }

    private void barChart(XSLFSlide s, SlideSpec.ChartSpec c, int n) {

        double max = c.values()
                .stream()
                .limit(n)
                .mapToDouble(v -> Math.max(0, v))
                .max()
                .orElse(1);

        if (max <= 0) {
            max = 1;
        }

        double x0 = 130;
        double yBase = 425;
        double plotH = 205;
        double slot = 700.0 / n;

        line(s, x0, yBase, 850, yBase, muted, 1);

        for (int i = 0; i < n; i++) {

            double v = Math.max(0, c.values().get(i));

            double bh = Math.max(3, plotH * v / max);
            double x = x0 + i * slot + slot * 0.25;

            rect(
                    s,
                    x,
                    yBase - bh,
                    slot * 0.5,
                    bh,
                    i % 2 == 0 ? primary : accent
            );

            text(
                    s,
                    fmt(v),
                    x - 8,
                    yBase - bh - 24,
                    slot * 0.5 + 16,
                    20,
                    10,
                    ink,
                    true
            );

            text(
                    s,
                    c.labels().get(i),
                    x - 18,
                    yBase + 10,
                    slot * 0.5 + 36,
                    35,
                    10,
                    muted,
                    false
            );
        }
    }

    private void lineChart(XSLFSlide s, SlideSpec.ChartSpec c, int n) {

        double max = c.values()
                .stream()
                .limit(n)
                .mapToDouble(v -> Math.max(0, v))
                .max()
                .orElse(1);

        if (max <= 0) {
            max = 1;
        }

        double x0 = 130;
        double x1 = 850;
        double y0 = 220;
        double y1 = 420;

        for (int g = 0; g <= 4; g++) {

            double gy = y0 + (y1 - y0) * g / 4.0;

            line(
                    s,
                    x0,
                    gy,
                    x1,
                    gy,
                    alpha(muted, 55),
                    1
            );
        }

        double px = 0;
        double py = 0;

        for (int i = 0; i < n; i++) {

            double x = n == 1
                    ? (x0 + x1) / 2
                    : x0 + (x1 - x0) * i / (n - 1);

            double y = y1
                    - (y1 - y0) * Math.max(0, c.values().get(i)) / max;

            if (i > 0) {
                line(s, px, py, x, y, primary, 3);
            }

            dot(s, x - 6, y - 6, 12, accent);

            text(
                    s,
                    fmt(c.values().get(i)),
                    x - 30,
                    y - 30,
                    60,
                    18,
                    9,
                    ink,
                    true
            );

            text(
                    s,
                    c.labels().get(i),
                    x - 45,
                    y1 + 12,
                    90,
                    28,
                    9,
                    muted,
                    false
            );

            px = x;
            py = y;
        }
    }

    private void addPieImage(
            XSLFSlide s,
            SlideSpec.ChartSpec c,
            int n,
            boolean doughnut
    ) throws Exception {

        int size = 300;

        BufferedImage img = new BufferedImage(
                size,
                size,
                BufferedImage.TYPE_INT_ARGB
        );

        Graphics2D g = img.createGraphics();

        try {
            g.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            double sum = c.values()
                    .stream()
                    .limit(n)
                    .mapToDouble(v -> Math.max(0, v))
                    .sum();

            if (sum <= 0) {
                sum = 1;
            }

            Color[] colors = chartColors();

            int start = 90;

            for (int i = 0; i < n; i++) {

                int extent = (int) Math.round(
                        360 * Math.max(0, c.values().get(i)) / sum
                );

                g.setColor(colors[i % colors.length]);

                g.fillArc(8, 8, 284, 284, start, -extent);

                start -= extent;
            }

            if (doughnut) {
                g.setColor(bg);
                g.fillOval(91, 91, 118, 118);
            }

        } finally {
            g.dispose();
        }

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        ImageIO.write(img, "png", bytes);

        XSLFPictureData pd = s.getSlideShow().addPicture(
                bytes.toByteArray(),
                PictureData.PictureType.PNG
        );

        XSLFPictureShape picture = s.createPicture(pd);

        picture.setAnchor(new Rectangle(82, 204, 292, 292));

        double total = c.values()
                .stream()
                .limit(n)
                .mapToDouble(v -> Math.max(0, v))
                .sum();

        if (total <= 0) {
            total = 1;
        }

        Color[] colors = chartColors();

        for (int i = 0; i < n; i++) {

            double y = 204 + i * 34;

            dot(s, 455, y + 4, 12, colors[i % colors.length]);

            text(
                    s,
                    c.labels().get(i)
                            + " / "
                            + fmt(c.values().get(i))
                            + " ("
                            + String.format(
                                    Locale.ROOT,
                                    "%.1f%%",
                                    100 * Math.max(0, c.values().get(i)) / total
                            )
                            + ")",
                    478,
                    y,
                    370,
                    25,
                    12,
                    ink,
                    false
            );
        }
    }

    private Color[] chartColors() {

        return new Color[]{
                primary,
                accent,
                new Color(39, 174, 130),
                new Color(245, 158, 11),
                new Color(88, 116, 210),
                new Color(222, 91, 125),
                new Color(120, 140, 155),
                new Color(160, 120, 210)
        };
    }

    // ---------------------------------------------------------
    // IMAGE FOCUS WITH REAL IMAGE SUPPORT
    // ---------------------------------------------------------

    private void imageFocus(
            XSLFSlide s,
            SlideSpec d,
            byte[] imageBytes
    ) {

        String description = !blank(d.visualDescription())
                ? d.visualDescription()
                : (!blank(d.imagePrompt())
                    ? d.imagePrompt()
                    : "A visual representation of the main topic.");

        card(s, 64, 190, 522, 275);

        boolean imageAdded = false;

        if (imageBytes != null && imageBytes.length > 0) {

            try {
                addCoverImage(
                        s,
                        imageBytes,
                        IMAGE_X,
                        IMAGE_Y,
                        IMAGE_W,
                        IMAGE_H
                );

                imageAdded = true;

            } catch (Exception ex) {
                // Keep the presentation usable if an image is invalid.
                log.warn("Could not embed image on slide '{}'; using visual fallback ({})",
                        d.title(), ex.getClass().getSimpleName());
                imageAdded = false;
            }
        }

        if (!imageAdded) {
            drawVisualFallback(s, description);
        }

        // Image caption / visual label.
        pill(
                s,
                imageAdded ? "TOPIC IMAGE" : "VISUAL CONCEPT",
                110,
                215,
                130,
                28,
                primary,
                Color.WHITE
        );

        // Supporting content.
        card(s, 608, 190, 288, 275);

        text(
                s,
                "KEY TAKEAWAYS",
                632,
                211,
                238,
                32,
                16,
                primary,
                true
        );

        List<String> items = safe(d.bullets());

        if (items.isEmpty()) {

            text(
                    s,
                    "Use this visual to reinforce the central idea of the slide.",
                    632,
                    258,
                    228,
                    120,
                    14,
                    ink,
                    false
            );

        } else {

            bulletColumn(
                    s,
                    items,
                    632,
                    258,
                    228,
                    178
            );
        }
    }

    /**
     * Draws the existing abstract fallback when no valid photo exists.
     */
    private void drawVisualFallback(
            XSLFSlide s,
            String description
    ) {

        rect(
                s,
                IMAGE_X,
                IMAGE_Y,
                IMAGE_W,
                IMAGE_H,
                tint(primary, family.isDark() ? 0.82 : 0.91)
        );

        rect(
                s,
                IMAGE_X,
                IMAGE_Y,
                IMAGE_W,
                7,
                primary
        );

        String subject = description == null ? "" : description.toLowerCase(Locale.ROOT);
        if (subject.matches(".*(earth|planet|biodiversity|flora|fauna|wildlife|forest|ocean|climate|nature).*")) {
            // A simple abstract globe keeps an image-led slide visually complete
            // without exposing Gemini's internal image direction as slide text.
            dot(s, 235, 230, 178, tint(primary, family.isDark() ? 0.72 : 0.82));
            dot(s, 256, 251, 136, tint(accent, family.isDark() ? 0.42 : 0.64));
            dot(s, 277, 270, 30, alpha(surface, 180));
            dot(s, 332, 298, 43, alpha(primary, 165));
            dot(s, 298, 338, 24, alpha(accent, 190));
            line(s, 170, 320, 382, 320, alpha(ink, 70), 1.2);
            line(s, 324, 235, 324, 414, alpha(ink, 70), 1.2);
        } else {
            dot(s, 365, 245, 105, accent);
            dot(s, 415, 305, 72, primary);
            dot(s, 280, 330, 30, alpha(surface, 180));
        }

        rect(s, 125, 365, 185, 5, accent);
        rect(s, 125, 378, 145, 3, alpha(primary, 150));
    }

    /**
     * Adds a real image to the slide.
     *
     * The image is center-cropped to the target aspect ratio.
     * It is never stretched or distorted.
     */
    private void addCoverImage(
            XSLFSlide slide,
            byte[] imageBytes,
            int x,
            int y,
            int width,
            int height
    ) throws Exception {

        if (imageBytes.length > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("Image exceeds the size limit");
        }

        BufferedImage source;

        try (ByteArrayInputStream input =
                     new ByteArrayInputStream(imageBytes)) {

            source = ImageIO.read(input);
        }

        if (source == null) {
            throw new IllegalArgumentException("Unsupported or invalid image");
        }

        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();

        if (sourceWidth <= 0
                || sourceHeight <= 0
                || sourceWidth > MAX_IMAGE_DIMENSION
                || sourceHeight > MAX_IMAGE_DIMENSION) {

            throw new IllegalArgumentException("Invalid image dimensions");
        }

        BufferedImage cropped = centerCrop(
                source,
                (double) width / height
        );

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        ImageIO.write(cropped, "png", output);

        XSLFPictureData pictureData =
                slide.getSlideShow().addPicture(
                        output.toByteArray(),
                        PictureData.PictureType.PNG
                );

        XSLFPictureShape picture = slide.createPicture(pictureData);

        picture.setAnchor(
                new Rectangle(x, y, width, height)
        );
    }

    /**
     * Crops an image around its center to match the requested aspect ratio.
     */
    private BufferedImage centerCrop(
            BufferedImage source,
            double targetAspect
    ) {

        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();

        double sourceAspect =
                (double) sourceWidth / sourceHeight;

        int cropWidth = sourceWidth;
        int cropHeight = sourceHeight;

        if (sourceAspect > targetAspect) {

            cropWidth = Math.max(
                    1,
                    (int) Math.round(sourceHeight * targetAspect)
            );

        } else if (sourceAspect < targetAspect) {

            cropHeight = Math.max(
                    1,
                    (int) Math.round(sourceWidth / targetAspect)
            );
        }

        int cropX = (sourceWidth - cropWidth) / 2;
        int cropY = (sourceHeight - cropHeight) / 2;

        BufferedImage cropped = new BufferedImage(
                cropWidth,
                cropHeight,
                BufferedImage.TYPE_INT_RGB
        );

        Graphics2D g = cropped.createGraphics();

        try {
            g.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC
            );

            g.setRenderingHint(
                    RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY
            );

            g.drawImage(
                    source,
                    0,
                    0,
                    cropWidth,
                    cropHeight,
                    cropX,
                    cropY,
                    cropX + cropWidth,
                    cropY + cropHeight,
                    null
            );

        } finally {
            g.dispose();
        }

        return cropped;
    }

    // ---------------------------------------------------------
    // QUOTE AND CONCLUSION
    // ---------------------------------------------------------

    private void quote(XSLFSlide s, SlideSpec d) {

        card(s, 90, 202, 780, 258, tint(surface, family.isDark() ? 0.04 : 0.08));

        text(s, "“", 118, 210, 100, 92, 76, accent, true);

        String q = blank(d.quote())
                ? d.subtitle()
                : d.quote();

        textCentered(s, q, 190, 260, 580, 112, 24, ink, true);

        if (!blank(d.quoteAuthor())) {

            text(
                    s,
                    "- " + d.quoteAuthor(),
                    205,
                    398,
                    550,
                    30,
                    13,
                    accent,
                    true
            );
        }
    }

    private void conclusion(XSLFSlide s, SlideSpec d, byte[] imageBytes) {
        boolean withImage = imageBytes != null && imageBytes.length > 0;
        card(s, 66, 198, 828, 272,
                tint(surface, family.isDark() ? 0.04 : 0.05));
        rect(s, 66, 198, 7, 272, accent);
        if (withImage) {
            try {
                addCoverImage(s, imageBytes, 690, 316, 172, 112);
            } catch (Exception ex) {
                log.warn("Could not embed conclusion image on slide '{}': {}",
                        d.title(), ex.getClass().getSimpleName());
                withImage = false;
            }
        }
        text(s, blank(d.subtitle()) ? "Thank you" : d.subtitle(),
                96, 218, withImage ? 550 : 760, 66, 30, primary, true);
        if (!blank(d.keyMessage())) {
            text(s, compact(d.keyMessage(), 145), 98, 278,
                    withImage ? 550 : 746, 44, 15, ink, true);
        }

        if (!safe(d.bullets()).isEmpty()) {
            bulletColumn(
                    s,
                    d.bullets(),
                    102,
                    333,
                    withImage ? 540 : 735,
                    105
            );
        }

        text(
                s,
                "THANK YOU  /  QUESTIONS  /  NEXT STEPS",
                100,
                444,
                650,
                20,
                10,
                muted,
                true
        );
    }

    // ---------------------------------------------------------
    // SHAPE HELPERS
    // ---------------------------------------------------------

    private void card(
            XSLFSlide s,
            double x,
            double y,
            double w,
            double h
    ) {
        card(s, x, y, w, h, surface);
    }

    private void card(
            XSLFSlide s,
            double x,
            double y,
            double w,
            double h,
            Color fill
    ) {

        XSLFAutoShape shape = s.createAutoShape();

        shape.setShapeType(ShapeType.ROUND_RECT);

        shape.setAnchor(new Rectangle(
                (int) x,
                (int) y,
                (int) w,
                (int) h
        ));

        shape.setFillColor(fill);

        shape.setLineColor(alpha(primary, 32));

        rect(s, x, y, 3, h, accent);
    }

    private void pill(
            XSLFSlide s,
            String value,
            double x,
            double y,
            double w,
            double h,
            Color fill,
            Color fg
    ) {

        XSLFAutoShape sh = s.createAutoShape();

        sh.setShapeType(ShapeType.ROUND_RECT);

        sh.setAnchor(new Rectangle(
                (int) x,
                (int) y,
                (int) w,
                (int) h
        ));

        sh.setFillColor(fill);
        sh.setLineColor(fill);

        textInBox(s, value, x + 5, y + 3, w - 10, h - 6,
                10, fg, true, true, 0, 0, 0, 0);
    }

    private void dot(
            XSLFSlide s,
            double x,
            double y,
            double d,
            Color c
    ) {

        XSLFAutoShape sh = s.createAutoShape();

        sh.setShapeType(ShapeType.ELLIPSE);

        sh.setAnchor(new Rectangle(
                (int) x,
                (int) y,
                (int) d,
                (int) d
        ));

        sh.setFillColor(c);
        sh.setLineColor(c);
    }

    /**
     * Draws connectors using normalized bounds.
     */
    private void line(
            XSLFSlide s,
            double x1,
            double y1,
            double x2,
            double y2,
            Color c,
            double width
    ) {

        XSLFConnectorShape sh = s.createConnector();

        sh.setShapeType(ShapeType.LINE);

        int left = (int) Math.min(x1, x2);
        int top = (int) Math.min(y1, y2);

        int w = Math.max(1, (int) Math.abs(x2 - x1));
        int h = Math.max(1, (int) Math.abs(y2 - y1));

        sh.setAnchor(new Rectangle(left, top, w, h));

        sh.setLineColor(c);
        sh.setLineWidth(width);
        sh.setFlipHorizontal(x2 < x1);
        sh.setFlipVertical(y2 < y1);
    }

    private void arrow(
            XSLFSlide s,
            double x1,
            double y1,
            double x2,
            double y2,
            Color c,
            double width
    ) {
        XSLFConnectorShape shape = s.createConnector();
        shape.setShapeType(ShapeType.LINE);
        int left = (int) Math.floor(Math.min(x1, x2));
        int top = (int) Math.floor(Math.min(y1, y2));
        int boxWidth = Math.max(1, (int) Math.ceil(Math.abs(x2 - x1)));
        int boxHeight = Math.max(1, (int) Math.ceil(Math.abs(y2 - y1)));
        shape.setAnchor(new Rectangle(left, top, boxWidth, boxHeight));
        shape.setFlipHorizontal(x2 < x1);
        shape.setFlipVertical(y2 < y1);
        shape.setLineColor(c);
        shape.setLineWidth(width);
        shape.setLineTailDecoration(DecorationShape.TRIANGLE);
    }

    private void textCentered(
            XSLFSlide s,
            String value,
            double x,
            double y,
            double w,
            double h,
            double size,
            Color color,
            boolean bold
    ) {
        if (value == null || value.isBlank() || w <= 0 || h <= 0) {
            return;
        }
        XSLFTextBox box = s.createTextBox();
        box.setAnchor(new Rectangle((int) x, (int) y, (int) w, (int) h));
        box.setWordWrap(true);
        box.setInsets(new Insets2D(3, 5, 3, 5));
        XSLFTextParagraph paragraph = box.addNewTextParagraph();
        paragraph.setSpaceAfter(0d);
        paragraph.setTextAlign(org.apache.poi.sl.usermodel.TextParagraph.TextAlign.CENTER);
        XSLFTextRun run = paragraph.addNewTextRun();
        run.setText(value);
        run.setFontFamily(bold ? headingFont : bodyFont);
        run.setFontSize(size);
        run.setFontColor(color);
        run.setBold(bold);
    }

    private void rect(
            XSLFSlide s,
            double x,
            double y,
            double w,
            double h,
            Color c
    ) {

        XSLFAutoShape sh = s.createAutoShape();

        sh.setShapeType(ShapeType.RECT);

        sh.setAnchor(new Rectangle(
                (int) x,
                (int) y,
                (int) w,
                (int) h
        ));

        sh.setFillColor(c);
        sh.setLineColor(c);
    }

    private void text(
            XSLFSlide s,
            String value,
            double x,
            double y,
            double w,
            double h,
            double size,
            Color color,
            boolean bold
    ) {

        if (value == null || value.isBlank() || w <= 0 || h <= 0) {
            return;
        }

        textInBox(s, value, x, y, w, h, size, color, bold, false, 4, 6, 4, 6);
    }

    private void textInBox(XSLFSlide s, String value, double x, double y, double w, double h,
                           double size, Color color, boolean bold, boolean centered,
                           double top, double right, double bottom, double left) {
        if (blank(value) || w <= 0 || h <= 0) return;
        XSLFTextBox box = s.createTextBox();
        box.setAnchor(new Rectangle((int)x, (int)y, (int)w, (int)h));
        box.setWordWrap(true);
        box.setInsets(new Insets2D(top, right, bottom, left));
        box.setVerticalAlignment(org.apache.poi.sl.usermodel.VerticalAlignment.MIDDLE);
        XSLFTextParagraph p = box.addNewTextParagraph();
        p.setSpaceBefore(0d);
        p.setSpaceAfter(0d);
        if (centered) p.setTextAlign(org.apache.poi.sl.usermodel.TextParagraph.TextAlign.CENTER);
        XSLFTextRun r = p.addNewTextRun();
        r.setText(value);
        r.setFontFamily(bold ? headingFont : bodyFont);
        r.setFontSize(size);
        r.setFontColor(color);
        r.setBold(bold);
    }

    private Color inkFor(Color fill) {
        double luminance = (0.2126 * fill.getRed() + 0.7152 * fill.getGreen() + 0.0722 * fill.getBlue()) / 255;
        return luminance < 0.48 ? Color.WHITE : Color.decode("#172235");
    }

    private String fitProcessLabel(String value, double width, double height, double fontSize) {
        String normalized = value == null ? "" : value.trim().replaceAll("\\s+", " ");
        int maxChars = Math.max(12, (int)(width / (fontSize * 0.56)) * Math.max(1, (int)(height / (fontSize * 1.28))));
        if (normalized.length() <= maxChars) return normalized;
        int cut = Math.max(1, maxChars - 1);
        int boundary = normalized.lastIndexOf(' ', cut);
        if (boundary < maxChars / 2) boundary = cut;
        return normalized.substring(0, boundary).stripTrailing() + "…";
    }

    // ---------------------------------------------------------
    // UTILITIES
    // ---------------------------------------------------------

    private static Color color(String hex) {
        return DesignFamily.Palette.color(hex);
    }

    private static Color tint(Color c, double amount) {

        return new Color(
                (int) (c.getRed() * (1 - amount) + 255 * amount),
                (int) (c.getGreen() * (1 - amount) + 255 * amount),
                (int) (c.getBlue() * (1 - amount) + 255 * amount)
        );
    }

    private static Color alpha(Color c, int alpha) {

        return new Color(
                c.getRed(),
                c.getGreen(),
                c.getBlue(),
                Math.max(0, Math.min(255, alpha))
        );
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static byte[] imageBytes(ImageAsset asset) {
        return asset == null ? null : asset.bytes();
    }

    private static String firstNonBlank(String first, String fallback) {
        return blank(first) ? fallback : first;
    }

    private static String compact(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, Math.max(0, maxLength - 1)).trim() + "…";
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static String fmt(double value) {

        return value == Math.rint(value)
                ? Long.toString((long) value)
                : String.format(Locale.ROOT, "%.2f", value);
    }
}
