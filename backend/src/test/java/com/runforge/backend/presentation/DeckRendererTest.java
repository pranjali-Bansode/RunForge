package com.runforge.backend.presentation;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFConnectorShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.sl.usermodel.LineDecoration.DecorationShape;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class DeckRendererTest {

    @Test
    void keepsLongFiveStageWorkflowLabelsInsideTwoRowCards() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        List<String> labels = List.of(
                "Collect sensor readings from remote LoRa nodes across the watershed",
                "Normalize timestamps and remove malformed telemetry records",
                "Forward validated packets through the gateway to the network server",
                "Apply application rules and store measurements for later analysis",
                "Present alerts and trends to operators through a monitoring dashboard");
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "LoRa monitoring"),
                Map.of("layout", "PROCESS", "title", "Data workflow", "steps", labels),
                Map.of("layout", "CONCLUSION", "title", "Summary", "bullets", List.of("Review alerts"))));
        DeckSpec deck = new DeckValidator().validate(plan, 3, DesignFamily.CORPORATE,
                "LoRa monitoring", "LoRa").deck();
        byte[] bytes = new DeckRenderer(deck.design()).render(deck);
        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            XSLFSlide slide = pptx.getSlides().get(1);
            List<XSLFTextShape> texts = slide.getShapes().stream()
                    .filter(XSLFTextShape.class::isInstance).map(XSLFTextShape.class::cast).toList();
            assertTrue(texts.stream().anyMatch(shape -> shape.getText().contains("…")),
                    "Overlong workflow labels are visibly shortened to fit their card");
            assertEquals(5, texts.stream().filter(shape -> shape.getText().matches("0[1-5]")).count(),
                    "All five steps have centered number badges");
            for (XSLFTextShape shape : texts) {
                var anchor = shape.getAnchor();
                assertTrue(anchor.getX() >= 0 && anchor.getY() >= 0
                                && anchor.getMaxX() <= 960 && anchor.getMaxY() <= 540,
                        "Workflow text stays within slide boundaries: " + anchor);
                assertNotNull(shape.getVerticalAlignment(), "Text alignment is explicit");
            }
        }
    }

    @Test
    void embedsSupportingImagesInSelectedLayoutsAndRendersVerifiedAttribution() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Urban nature"),
                Map.of("layout", "BULLETS", "title", "Urban tree cover",
                        "visualType", "IMAGE", "imagePrompt", "urban forest canopy",
                        "bullets", List.of("Trees cool streets", "Canopies support wildlife")),
                Map.of("layout", "TWO_COLUMN", "title", "Planning green streets",
                        "visualType", "IMAGE", "imagePrompt", "city tree planting",
                        "leftTitle", "Design", "rightTitle", "Benefits",
                        "leftBullets", List.of("Choose resilient species", "Plan for mature canopy"),
                        "rightBullets", List.of("Reduce heat", "Improve shade")),
                Map.of("layout", "CONCLUSION", "title", "A greener city",
                        "bullets", List.of("Design for people", "Protect connected habitats"))));
        DeckSpec deck = new DeckValidator().validate(plan, 4, DesignFamily.CORPORATE,
                "Urban nature", "Urban nature").deck();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(400, 250, BufferedImage.TYPE_INT_RGB), "png", output);
        ImageAsset asset = new ImageAsset(output.toByteArray(),
                "https://commons.wikimedia.org/wiki/File:Urban_tree", "Urban tree canopy",
                "Example Creator", "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/");

        byte[] bytes = new DeckRenderer(deck.design()).renderWithImageAssets(deck,
                Map.of(1, asset, 2, asset));
        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            for (int index : List.of(1, 2)) {
                XSLFSlide slide = pptx.getSlides().get(index);
                List<org.apache.poi.xslf.usermodel.XSLFPictureShape> pictures = slide.getShapes().stream()
                        .filter(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::isInstance)
                        .map(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::cast)
                        .toList();
                assertFalse(pictures.isEmpty(),
                        "Selected content layouts should embed an image");
                assertNotNull(pictures.getFirst().getPictureData(),
                        "Reopened PPTX image relationship should resolve");
                assertTrue(pictures.getFirst().getPictureData().getData().length > 0,
                        "Reopened PPTX should retain nonempty image bytes");
                assertTrue(slideText(slide).contains("Urban tree canopy"));
                assertTrue(slideText(slide).contains("Example Creator"));
                assertTrue(slideText(slide).contains("CC BY 4.0"));
            }
            assertFalse(pptx.getSlides().get(3).getShapes().stream()
                    .anyMatch(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::isInstance),
                    "Images are not forced into a conclusion slide");
        }
    }

    @Test
    void embedsRequestedImagesOnTitleProcessAndConclusionLayouts() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode plan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Living Earth",
                        "visualType", "IMAGE", "imagePrompt", "Earth from orbit",
                        "visualDescription", "Blue planet above the horizon"),
                Map.of("layout", "PROCESS", "title", "Protecting ecosystems",
                        "visualType", "PROCESS", "imagePrompt", "Restoring coastal habitat",
                        "steps", List.of("Assess", "Restore", "Monitor")),
                Map.of("layout", "CONCLUSION", "title", "A healthier planet",
                        "imagePrompt", "Regenerated coastal forest",
                        "bullets", List.of("Protect habitats", "Restore ecosystems"))));
        DeckSpec deck = new DeckValidator().validate(plan, 3, DesignFamily.SCIENTIFIC,
                "Living Earth", "Living Earth").deck();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(400, 250, BufferedImage.TYPE_INT_RGB), "png", output);
        ImageAsset asset = new ImageAsset(output.toByteArray(),
                "https://commons.wikimedia.org/wiki/File:Earth", "Earth from orbit",
                "Example Creator", "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/");

        byte[] rendered = new DeckRenderer(deck.design()).renderWithImageAssets(deck,
                Map.of(0, asset, 1, asset, 2, asset));
        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(rendered))) {
            assertEquals(3, pptx.getSlides().size());
            for (int i = 0; i < 3; i++) {
                assertTrue(pptx.getSlides().get(i).getShapes().stream()
                        .anyMatch(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::isInstance),
                        "Requested image should be embedded on slide " + (i + 1));
            }
            assertTrue(slideText(pptx.getSlides().getFirst()).contains("Earth from orbit"),
                    "A title slide image retains available attribution");
        }
    }

    @Test
    void invalidImageFallsBackToVisualAndEmptyAttributionMetadataIsOmitted() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        DeckSpec deck = new DeckValidator().validate(
                PresentationTestFixtures.allLayoutsPlan(mapper),
                SlideLayout.values().length,
                DesignFamily.MINIMAL,
                "All layouts",
                "Fallback validation").deck();
        int imageSlideIndex = -1;
        for (int i = 0; i < deck.slides().size(); i++) {
            if (deck.slides().get(i).layout() == SlideLayout.IMAGE_FOCUS) {
                imageSlideIndex = i;
                break;
            }
        }
        assertTrue(imageSlideIndex >= 0);
        ImageAsset invalid = new ImageAsset(new byte[]{1, 2, 3, 4}, "", "", "", "", "");

        byte[] bytes = new DeckRenderer(deck.design()).renderWithImageAssets(
                deck, Map.of(imageSlideIndex, invalid));
        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            assertEquals(SlideLayout.values().length, pptx.getSlides().size());
            XSLFSlide imageSlide = pptx.getSlides().get(imageSlideIndex);
            assertTrue(slideText(imageSlide).contains("VISUAL CONCEPT"),
                    "An invalid image should use the existing visual fallback");
            assertFalse(imageSlide.getShapes().stream()
                    .anyMatch(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::isInstance));
            assertFalse(slideText(imageSlide).contains("Image:"),
                    "Empty optional metadata should not create invented attribution");
            assertFalse(slideText(imageSlide).contains("A clear, relevant test visual"),
                    "Internal visual direction must not be printed as placeholder content");
            assertFalse(slideText(imageSlide).contains("A test subject in context"),
                    "Internal image prompts must not be visible on the slide");
        }
    }

    @Test
    void rendersPptxContainingEverySupportedLayoutWithoutExternalServices() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        DeckSpec deck = new DeckValidator().validate(
                PresentationTestFixtures.allLayoutsPlan(mapper),
                SlideLayout.values().length,
                DesignFamily.CORPORATE,
                "All layouts",
                "Layout coverage").deck();

        byte[] pptxBytes = new DeckRenderer(deck.design()).render(deck);

        assertNotNull(pptxBytes);
        assertTrue(pptxBytes.length > 0);
        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(pptxBytes))) {
            assertEquals(SlideLayout.values().length, pptx.getSlides().size());
            for (int i = 0; i < pptx.getSlides().size(); i++) {
                XSLFSlide slide = pptx.getSlides().get(i);
                assertFalse(slide.getShapes().isEmpty(),
                        "Rendered slide " + (i + 1) + " should contain shapes");
                for (var shape : slide.getShapes()) {
                    if (shape instanceof XSLFTextShape textShape) {
                        var anchor = textShape.getAnchor();
                        assertTrue(anchor.getX() >= 0 && anchor.getY() >= 0,
                                "Text starts inside slide bounds");
                        assertTrue(anchor.getMaxX() <= 960 && anchor.getMaxY() <= 540,
                                "Text remains inside slide bounds: " + anchor);
                    }
                }
            }
        }
    }

    @Test
    void drawsOnlyDeclaredDiagramEdgesFromTheirActualSourceToTarget() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode rawPlan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "System model"),
                Map.of("layout", "DIAGRAM", "title", "Learning flow",
                        "nodes", List.of(
                                Map.of("id", "source", "label", "Examples"),
                                Map.of("id", "model", "label", "Model"),
                                Map.of("id", "result", "label", "Prediction")),
                        "edges", List.of(
                                Map.of("from", "source", "to", "model", "label", "trains"),
                                Map.of("from", "source", "to", "result", "label", "informs"))),
                Map.of("layout", "CONCLUSION", "title", "Summary",
                        "bullets", List.of("Relationships are explicit"))));
        DeckSpec deck = new DeckValidator().validate(
                rawPlan, 3, DesignFamily.CORPORATE, "System model", "System model").deck();
        byte[] pptxBytes = new DeckRenderer(deck.design()).render(deck);

        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(pptxBytes))) {
            List<XSLFConnectorShape> connectors = pptx.getSlides().get(1).getShapes().stream()
                    .filter(XSLFConnectorShape.class::isInstance)
                    .map(XSLFConnectorShape.class::cast)
                    .toList();
            assertEquals(2, connectors.size(),
                    "Only the two declared source-to-target relationships are drawn");
            assertTrue(connectors.stream().allMatch(connector ->
                    connector.getLineTailDecoration() == DecorationShape.TRIANGLE));
            assertTrue(connectors.stream().allMatch(connector ->
                    Math.abs(connector.getAnchor().getX() - 232) < 4
                            && Math.abs(connector.getAnchor().getMaxX() - 728) < 4),
                    "Both connectors originate at the source node and end in the target layer");
            assertNotEquals(connectors.get(0).getAnchor().getY(),
                    connectors.get(1).getAnchor().getY(),
                    "Edges to separate target nodes should follow separate paths");
        }
    }

    @Test
    void rendersTimelineMilestoneDescriptionsAndChartAndStatisticContent() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode rawPlan = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "A changing field"),
                Map.of("layout", "TIMELINE", "title", "Key milestones",
                        "milestones", List.of(
                                Map.of("date", "1950", "title", "Early work",
                                        "description", "Researchers formalize the field"),
                                Map.of("date", "Today", "title", "Modern adoption",
                                        "description", "Tools reach broad audiences"))),
                Map.of("layout", "STATISTICS", "title", "Reliable measures",
                        "stats", List.of(
                                Map.of("value", "12", "label", "Test count"),
                                Map.of("value", "24", "label", "Example count"))),
                Map.of("layout", "CHART", "title", "Measured change",
                        "chart", Map.of("type", "BAR", "title", "Quarterly values",
                                "labels", List.of("Q1", "Q2"), "values", List.of(4, 7),
                                "unit", "items")),
                Map.of("layout", "CONCLUSION", "title", "Closing",
                        "bullets", List.of("Use measures carefully"))));
        DeckSpec deck = new DeckValidator().validate(
                rawPlan, 5, DesignFamily.SCIENTIFIC, "A changing field", "Science").deck();
        byte[] pptxBytes = new DeckRenderer(deck.design()).render(deck);

        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(pptxBytes))) {
            assertTrue(slideText(pptx.getSlides().get(1))
                    .contains("Researchers formalize the field"));
            assertTrue(slideText(pptx.getSlides().get(1))
                    .contains("Tools reach broad audiences"));
            assertTrue(slideText(pptx.getSlides().get(2)).contains("Test count"));
            String chartText = slideText(pptx.getSlides().get(3));
            assertTrue(chartText.contains("Quarterly values"));
            assertTrue(chartText.contains("Q1"));
            assertTrue(chartText.contains("Q2"));
        }
    }

    @Test
    void preservesFamilyBackgroundTypographyAndAccentTreatment() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        DeckSpec base = new DeckValidator().validate(
                PresentationTestFixtures.validThreeSlidePlan(mapper),
                3, DesignFamily.CORPORATE, "Test presentation", "Test presentation").deck();
        Set<Color> backgrounds = new java.util.HashSet<>();

        for (DesignFamily family : DesignFamily.values()) {
            DeckSpec deck = new DeckSpec(
                    base.title(), family, family.description(), base.slides(), base.storyArc());
            byte[] bytes = new DeckRenderer(family).render(deck);
            StringBuilder topic = new StringBuilder(deck.title())
                    .append(' ').append(deck.designReason());
            deck.slides().forEach(slide -> topic.append(' ')
                    .append(slide.title()).append(' ')
                    .append(slide.subtitle()).append(' ')
                    .append(slide.purpose()).append(' ')
                    .append(slide.keyMessage()).append(' ')
                    .append(slide.visualDescription()).append(' ')
                    .append(slide.imagePrompt()));
            Color expectedAccent = Color.decode(
                    family.paletteForTopic(topic.toString()).accent());
            try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
                XSLFSlide title = pptx.getSlides().getFirst();
                Color expectedBackground = Color.decode(family.palette().background());
                assertEquals(expectedBackground, title.getBackground().getFillColor());
                backgrounds.add(title.getBackground().getFillColor());
                assertTrue(title.getShapes().stream()
                        .filter(XSLFTextShape.class::isInstance)
                        .map(XSLFTextShape.class::cast)
                        .flatMap(shape -> shape.getTextParagraphs().stream())
                        .flatMap(paragraph -> paragraph.getTextRuns().stream())
                        .anyMatch(run -> family.headingFont().equals(run.getFontFamily())));
                assertTrue(title.getShapes().stream()
                        .filter(org.apache.poi.xslf.usermodel.XSLFAutoShape.class::isInstance)
                        .map(org.apache.poi.xslf.usermodel.XSLFAutoShape.class::cast)
                        .anyMatch(shape -> expectedAccent.equals(shape.getFillColor())));
            }
        }
        assertEquals(DesignFamily.values().length, backgrounds.size(),
                "Each family should retain a distinguishable background color");
    }

    private String slideText(XSLFSlide slide) {
        return slide.getShapes().stream()
                .filter(XSLFTextShape.class::isInstance)
                .map(XSLFTextShape.class::cast)
                .map(XSLFTextShape::getText)
                .collect(Collectors.joining(" "));
    }

}
