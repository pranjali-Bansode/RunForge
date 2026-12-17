
package com.runforge.backend.presentation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class PresentationGenerationService {

    private static final Logger log =
            LoggerFactory.getLogger(PresentationGenerationService.class);

    private final JsonMapper mapper;
    private final GeminiPlanner planner;
    private final CommonsImageService imageService;

    public PresentationGenerationService(
            JsonMapper mapper,
            GeminiPlanner planner,
            CommonsImageService imageService
    ) {
        this.mapper = mapper;
        this.planner = planner;
        this.imageService = imageService;
    }

    public byte[] generatePresentation(JsonNode payload) {

        try {
            String title = payload.path("title").asText("").trim();
            String presentationType =
                    payload.path("presentationType").asText("OTHER");

            int slideCount = payload.path("slideCount").asInt(8);

            String instructions =
                    payload.path("instructions").asText("").trim();

            String designPreference =
                    payload.path("designPreference").asText("AUTO").trim();

            if (title.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Presentation title is required"
                );
            }

            if (slideCount < 3 || slideCount > 30) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Slide count must be between 3 and 30"
                );
            }

            DesignFamily requestedDesign =
                    resolveDesignPreference(designPreference);

            DeckSpec deck = planner.plan(
                    title,
                    presentationType,
                    slideCount,
                    instructions,
                    requestedDesign
            );

            log.info(
                    "Presentation plan created: {} slides, design {}",
                    deck.slides().size(),
                    deck.design()
            );

            // Image retrieval is optional. A failure must not stop PPTX generation.
            Map<Integer, ImageAsset> images = imageService.fetchImageAssets(deck);

            log.info(
                    "Rendering presentation with {} retrieved images",
                    images.size()
            );

            return new DeckRenderer(deck.design()).renderWithImageAssets(deck, images);

        } catch (GeminiApiException | ResourceAccessException ex) {
            // Preserve provider status and transport failure classification for
            // the async worker. Provider responses are never copied into logs.
            throw ex;

        } catch (ResponseStatusException ex) {
            throw ex;

        } catch (DeckValidationException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Gemini returned an unusable presentation plan: "
                            + ex.getMessage(),
                    ex
            );

        } catch (Exception ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Presentation generation failed: " + ex.getMessage(),
                    ex
            );
        }
    }

    private DesignFamily resolveDesignPreference(String designPreference) {

        if (designPreference == null
                || designPreference.isBlank()
                || "AUTO".equalsIgnoreCase(designPreference)) {
            return null;
        }

        return DesignFamily.parse(designPreference).orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unknown design preference \"" + designPreference
                                + "\". Allowed: AUTO, "
                                + Arrays.stream(DesignFamily.values())
                                .map(Enum::name)
                                .collect(Collectors.joining(", "))
                )
        );
    }
}
