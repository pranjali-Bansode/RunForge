package com.runforge.backend.presentation;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PresentationGenerationServiceTest {

    @Mock
    private GeminiPlanner planner;

    @Mock
    private CommonsImageService imageService;

    @Test
    void generatesThreeSlidePptxWithPlannerAndImageRetrievalMocked() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        DeckSpec plannedDeck = new DeckValidator().validate(
                PresentationTestFixtures.validThreeSlidePlan(mapper),
                3,
                DesignFamily.CORPORATE,
                "Test presentation",
                "Test presentation").deck();
        when(planner.plan(
                "Test presentation", "EDUCATIONAL", 3, "", DesignFamily.CORPORATE))
                .thenReturn(plannedDeck);
        when(imageService.fetchImageAssets(plannedDeck)).thenReturn(Map.of());

        PresentationGenerationService service =
                new PresentationGenerationService(mapper, planner, imageService);
        JsonNode payload = mapper.readTree("""
                {
                  "title": "Test presentation",
                  "presentationType": "EDUCATIONAL",
                  "slideCount": 3,
                  "designPreference": "CORPORATE",
                  "instructions": ""
                }
                """);

        byte[] pptxBytes = service.generatePresentation(payload);

        assertTrue(pptxBytes.length > 0);
        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(pptxBytes))) {
            assertEquals(3, pptx.getSlides().size());
        }
        verify(planner).plan(
                "Test presentation", "EDUCATIONAL", 3, "", DesignFamily.CORPORATE);
        verify(imageService).fetchImageAssets(plannedDeck);
        verifyNoMoreInteractions(planner, imageService);
    }

    @Test
    void passesRetrievedImageThroughRenderingIntoReopenedPptx() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode raw = PresentationTestFixtures.plan(mapper, List.of(
                Map.of("layout", "TITLE", "title", "Living ecosystems"),
                Map.of("layout", "IMAGE_FOCUS", "title", "Biodiversity hotspots",
                        "visualType", "IMAGE", "imagePrompt", "Tropical rainforest canopy",
                        "visualDescription", "Aerial view of a tropical rainforest canopy",
                        "bullets", List.of("Species thrive in connected habitats")),
                Map.of("layout", "CONCLUSION", "title", "Protect connected habitats",
                        "bullets", List.of("Conserve biodiversity", "Restore ecosystems"))));
        DeckSpec plannedDeck = new DeckValidator().validate(raw, 3, DesignFamily.SCIENTIFIC,
                "Living ecosystems", "Ecology").deck();
        when(planner.plan("Living ecosystems", "EDUCATIONAL", 3, "", DesignFamily.SCIENTIFIC))
                .thenReturn(plannedDeck);
        ByteArrayOutputStream imageBytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(420, 260, BufferedImage.TYPE_INT_RGB),
                "png", imageBytes));
        ImageAsset asset = new ImageAsset(imageBytes.toByteArray(),
                "https://commons.wikimedia.org/wiki/File:Rainforest", "Rainforest canopy",
                "", "", "");
        when(imageService.fetchImageAssets(plannedDeck)).thenReturn(Map.of(1, asset));
        PresentationGenerationService service = new PresentationGenerationService(
                mapper, planner, imageService);
        JsonNode payload = mapper.readTree("""
                {"title":"Living ecosystems","presentationType":"EDUCATIONAL","slideCount":3,
                 "designPreference":"SCIENTIFIC","instructions":""}
                """);

        byte[] pptxBytes = service.generatePresentation(payload);

        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(pptxBytes))) {
            assertEquals(3, pptx.getSlides().size());
            var picture = pptx.getSlides().get(1).getShapes().stream()
                    .filter(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::isInstance)
                    .map(org.apache.poi.xslf.usermodel.XSLFPictureShape.class::cast)
                    .findFirst().orElseThrow();
            assertNotNull(picture.getPictureData());
            assertTrue(picture.getPictureData().getData().length > 0);
        }
        verify(imageService).fetchImageAssets(plannedDeck);
        verifyNoMoreInteractions(planner, imageService);
    }
}
