package com.runforge.backend.presentation;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CommonsImageServiceTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void ranksRelevantCandidatesAndPreservesCommonsAttribution() throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(searchJson(List.of(
                        page("Nature photo", "", png),
                        page("Solar panels in a city", "solar panels renewable energy", png))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/relevant.png"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));

        Map<Integer, ImageAsset> images = test.service.fetchImageAssets(deck(
                slide("Solar energy in cities", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE,
                        "Solar panels on urban rooftops", "Solar photovoltaic panels in a city")));

        ImageAsset asset = images.get(0);
        assertNotNull(asset);
        assertEquals("Solar panels in a city", asset.title());
        assertEquals("Example Creator", asset.author());
        assertEquals("CC BY 4.0", asset.license());
        assertEquals("https://creativecommons.org/licenses/by/4.0/", asset.licenseUrl());
        assertEquals("https://commons.wikimedia.org/wiki/File:Solar", asset.sourceUrl());
        test.server.verify();
    }

    @Test
    void usesSpecificPromptTermsAndAcceptsDescriptiveCommonsResultWithDifferentWording() throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andExpect(request -> {
                    String query = java.net.URLDecoder.decode(
                            request.getURI().getRawQuery(), java.nio.charset.StandardCharsets.UTF_8);
                    assertTrue(query.contains("biodiversity flora fauna"), query);
                })
                .andRespond(withSuccess(searchJson(List.of(
                        page("Mangrove habitat with shorebirds",
                                "Native plants and coastal wetland supporting migratory birds", png))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/relevant.png"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));

        Map<Integer, ImageAsset> images = test.service.fetchImageAssets(deck(slide(
                "Biodiversity: The Web of Life", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE,
                "Explain healthy ecosystems", "A rich photographic collage celebrating diverse flora and fauna, highlighting an interconnected web of life")));

        assertNotNull(images.get(0), "A descriptive search result should survive vocabulary mismatch");
        test.server.verify();
    }

    @Test
    void rejectsInvalidImageThenAcceptsSupportedPngAndJpegBytes() throws Exception {
        for (String format : List.of("png", "jpeg")) {
            TestClient test = client();
            byte[] valid = image(format);
            test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                    .andRespond(withSuccess(searchJson(List.of(
                            page("Invalid", "marine coral reef", new byte[0]),
                            page("Coral reef", "coral reef", valid))),
                            org.springframework.http.MediaType.APPLICATION_JSON));
            test.server.expect(requestTo("https://upload.wikimedia.org/relevant.png"))
                    .andRespond(withSuccess("not-an-image", org.springframework.http.MediaType.TEXT_PLAIN));
            test.server.expect(requestTo("https://upload.wikimedia.org/relevant.png"))
                    .andRespond(withSuccess(valid, format.equals("png")
                            ? org.springframework.http.MediaType.IMAGE_PNG
                            : org.springframework.http.MediaType.IMAGE_JPEG));

            Map<Integer, ImageAsset> result = test.service.fetchImageAssets(deck(
                    slide("Coral reef ecosystems", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE,
                            "Coral reef habitat", "Coral reef")));
            assertNotNull(result.get(0), format + " image should be accepted after invalid bytes");
            test.server.verify();
        }
    }

    @Test
    void acceptsWikimediaThumbnailMimeVariantsAndRejectsUnsafeOrUnsupportedMetadata() throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        String valid = pageWithSource("Coral reef", "coral reef habitat", "reef", "reef.jpg")
                .replace("reef.jpg.png", "reef.jpg")
                .replace("\"mime\":\"image/png\",\"thumbmime\":\"image/png\"",
                        "\"mime\":\"image/svg+xml\",\"thumbmime\":\"IMAGE/JPEG; charset=binary\"");
        String unsafe = pageWithSource("Coral reef unsafe", "coral reef habitat", "unsafe", "unsafe.png")
                .replace("https://upload.wikimedia.org/unsafe.png", "http://upload.wikimedia.org/unsafe.png");
        String unsupported = pageWithSource("Coral reef vector", "coral reef habitat", "vector", "vector.svg")
                .replace("\"mime\":\"image/png\",\"thumbmime\":\"image/png\"",
                        "\"mime\":\"image/svg+xml\",\"thumbmime\":\"image/svg+xml\"");
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(searchJson(List.of(valid, unsafe, unsupported)),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/reef.jpg"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));

        Map<Integer, ImageAsset> result = test.service.fetchImageAssets(deck(slide(
                "Coral reef", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE, "Coral reef", "Coral reef habitat")));

        assertNotNull(result.get(0), "Raster thumbnail MIME should win over unsupported original SVG MIME");
        test.server.verify();
    }

    @Test
    void avoidsDuplicateCommonsImageAcrossSlidesAndOnlyRequestsPurposefulLayouts() throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        String response = searchJson(List.of(page("Urban forest", "urban forest", png)));
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(response, org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/relevant.png"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(response, org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(response, org.springframework.http.MediaType.APPLICATION_JSON));

        DeckSpec deck = new DeckSpec("Cities", DesignFamily.CORPORATE, "", List.of(
                slide("Opening", SlideLayout.TITLE, VisualType.NONE, "", ""),
                slide("Urban forest", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE, "Urban forest", "Urban forest canopy"),
                slide("Urban tree cover", SlideLayout.BULLETS, VisualType.IMAGE, "Urban forest", "Urban forest canopy")), "");
        Map<Integer, ImageAsset> result = test.service.fetchImageAssets(deck);
        assertEquals(1, result.size());
        assertTrue(result.containsKey(1));
        test.server.verify();
    }

    @Test
    void retrievesDifferentImagesForDifferentSlides() throws Exception {
        TestClient test = client();
        byte[] reefImage = image("png", 0x1f8a70);
        byte[] forestImage = image("png", 0x3478a8);
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(searchJson(List.of(pageWithSource(
                        "Coral reef", "coral reef ecosystem", "reef"))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/reef.png"))
                .andRespond(withSuccess(reefImage, org.springframework.http.MediaType.IMAGE_PNG));
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(searchJson(List.of(pageWithSource(
                        "Rainforest canopy", "tropical rainforest canopy", "rainforest"))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/rainforest.png"))
                .andRespond(withSuccess(forestImage, org.springframework.http.MediaType.IMAGE_PNG));

        DeckSpec deck = new DeckSpec("Living planet", DesignFamily.SCIENTIFIC, "", List.of(
                slide("Opening", SlideLayout.TITLE, VisualType.NONE, "", ""),
                slide("Coral reef ecosystems", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE,
                        "Marine habitat", "Coral reef"),
                slide("Tropical rainforest", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE,
                        "Forest biodiversity", "Rainforest canopy"),
                slide("Conclusion", SlideLayout.CONCLUSION, VisualType.NONE, "", "")), "");
        Map<Integer, ImageAsset> images = test.service.fetchImageAssets(deck);

        assertEquals(2, images.size());
        assertEquals("https://commons.wikimedia.org/wiki/File:reef", images.get(1).sourceUrl());
        assertEquals("https://commons.wikimedia.org/wiki/File:rainforest", images.get(2).sourceUrl());
        assertFalse(java.util.Arrays.equals(images.get(1).bytes(), images.get(2).bytes()));
        test.server.verify();
    }

    @Test
    void commonsFailureIsNonFatal() {
        TestClient test = client();
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withServerError());
        Map<Integer, ImageAsset> result = test.service.fetchImageAssets(deck(
                slide("Bird migration", SlideLayout.IMAGE_FOCUS, VisualType.IMAGE,
                        "Migrating geese", "Migrating geese")));
        assertTrue(result.isEmpty());
        test.server.verify();
    }

    @Test
    void titleWithImagePromptIsEligibleAndQueryIncludesAllContextFields() throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andExpect(request -> {
                    String query = java.net.URLDecoder.decode(request.getURI().getRawQuery(),
                            java.nio.charset.StandardCharsets.UTF_8).toLowerCase();
                    assertTrue(query.contains("earth"), query);
                    assertTrue(query.contains("planetary future"), query);
                    assertTrue(query.contains("climate coast"), query);
                    assertTrue(query.contains("visual coastline"), query);
                    assertTrue(query.contains("opening story"), query);
                    assertTrue(query.contains("protect habitat"), query);
                })
                .andRespond(withSuccess(searchJson(List.of(pageWithSource(
                        "Coastal habitat", "Coastal habitat and wildlife", "title-image"))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/title-image.png"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));

        SlideSpec slide = slide("Planetary future", SlideLayout.TITLE, VisualType.IMAGE,
                "Opening story", "Climate coast study");
        slide = withVisualDescription(slide, "Visual coastline", "Protect habitats");
        Map<Integer, ImageAsset> result = test.service.fetchImageAssets(new DeckSpec(
                "Earth", DesignFamily.SCIENTIFIC, "", List.of(slide), ""));

        assertTrue(result.containsKey(0));
        test.server.verify();
    }

    @Test
    void processWithImagePromptIsEligibleEvenWhenVisualTypeIsProcess() throws Exception {
        assertImageRetrieved(SlideLayout.PROCESS, VisualType.PROCESS,
                "Solar installation steps", "Panels installed on city rooftops");
    }

    @Test
    void conclusionWithImagePromptIsEligible() throws Exception {
        assertImageRetrieved(SlideLayout.CONCLUSION, VisualType.NONE,
                "Earth protected by future generations", "Healthy planet and forest habitat");
    }

    @Test
    void conclusionWithoutImageRequestIsSkipped() {
        TestClient test = client();
        SlideSpec conclusion = slide("Closing", SlideLayout.CONCLUSION, VisualType.NONE,
                "Summary", "");
        Map<Integer, ImageAsset> result = test.service.fetchImageAssets(deck(conclusion));
        assertTrue(result.isEmpty());
        test.server.verify();
    }

    @Test
    void textOnlySlidesDoNotCallWikimedia() {
        TestClient test = client();
        DeckSpec textOnly = new DeckSpec("Text deck", DesignFamily.MINIMAL, "", List.of(
                slide("Introduction", SlideLayout.TITLE, VisualType.NONE, "Opening", ""),
                slide("Key points", SlideLayout.BULLETS, VisualType.NONE, "Explain", ""),
                slide("Closing", SlideLayout.CONCLUSION, VisualType.NONE, "Summary", "")), "");
        assertTrue(test.service.fetchImageAssets(textOnly).isEmpty());
        test.server.verify();
    }

    @Test
    void visualDescriptionAloneMakesAnImageFocusSlideEligible() throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(searchJson(List.of(pageWithSource(
                        "Coral habitat", "Coral habitat wildlife", "description-only"))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/description-only.png"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));
        SlideSpec focus = withVisualDescription(slide("Coral reefs", SlideLayout.IMAGE_FOCUS,
                VisualType.NONE, "", ""), "Underwater coral reef", "");
        assertTrue(test.service.fetchImageAssets(deck(focus)).containsKey(0));
        test.server.verify();
    }

    private void assertImageRetrieved(SlideLayout layout, VisualType visualType,
                                      String title, String prompt) throws Exception {
        TestClient test = client();
        byte[] png = image("png");
        test.server.expect(requestTo(org.hamcrest.Matchers.containsString("generator=search")))
                .andRespond(withSuccess(searchJson(List.of(pageWithSource(
                        "Relevant subject", "Relevant subject and habitat", "fixture"))),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        test.server.expect(requestTo("https://upload.wikimedia.org/fixture.png"))
                .andRespond(withSuccess(png, org.springframework.http.MediaType.IMAGE_PNG));
        assertTrue(test.service.fetchImageAssets(deck(slide(title, layout, visualType,
                "Explain the subject", prompt))).containsKey(0));
        test.server.verify();
    }

    private SlideSpec withVisualDescription(SlideSpec source, String description, String keyMessage) {
        return new SlideSpec(source.title(), source.subtitle(), source.layout(), source.visualType(),
                description, source.imagePrompt(), source.bullets(), source.leftTitle(), source.rightTitle(),
                source.leftBullets(), source.rightBullets(), source.steps(), source.nodes(), source.edges(),
                source.stats(), source.quote(), source.quoteAuthor(), source.chart(), source.speakerNotes(),
                source.purpose(), keyMessage, source.transitionFromPrevious(), source.milestones());
    }

    private DeckSpec deck(SlideSpec slide) {
        return new DeckSpec("Test deck", DesignFamily.CORPORATE, "", List.of(slide), "");
    }

    private SlideSpec slide(String title, SlideLayout layout, VisualType visual,
                            String purpose, String imagePrompt) {
        return new SlideSpec(title, "", layout, visual, "", imagePrompt,
                List.of("Supporting detail"), "Left", "Right", List.of("Left detail"),
                List.of("Right detail"), List.of("Step one", "Step two"), List.of(), List.of(),
                List.of(), "", "", null, "", purpose, "Key message", "", List.of());
    }

    private TestClient client() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new TestClient(new CommonsImageService(mapper, builder.build(), 0), server);
    }

    private byte[] image(String format) throws Exception {
        BufferedImage image = new BufferedImage(400, 250, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, output));
        return output.toByteArray();
    }

    private byte[] image(String format, int rgb) throws Exception {
        BufferedImage image = new BufferedImage(400, 250, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) image.setRGB(x, y, rgb);
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, output));
        return output.toByteArray();
    }

    private String searchJson(List<String> pages) {
        return "{\"query\":{\"pages\":{" + String.join(",", pages) + "}}}";
    }

    private String page(String title, String description, byte[] ignored) {
        return pageWithSource(title, description, "Solar", "relevant");
    }

    private String pageWithSource(String title, String description, String slug) {
        return pageWithSource(title, description, slug, slug);
    }

    private String pageWithSource(String title, String description,
                                  String sourceSlug, String downloadSlug) {
        String file = title.equals("Solar panels in a city") ? "File:Solar panels in a city" : "File:" + title;
        String info = "{\"url\":\"https://commons.wikimedia.org/wiki/File:" + sourceSlug + "\","
                + "\"thumburl\":\"https://upload.wikimedia.org/" + downloadSlug + ".png\","
                + "\"mime\":\"image/png\",\"thumbmime\":\"image/png\","
                + "\"extmetadata\":{\"ObjectName\":{\"value\":\"" + title + "\"},"
                + "\"ImageDescription\":{\"value\":\"" + description + "\"},"
                + "\"Artist\":{\"value\":\"<a>Example Creator</a>\"},"
                + "\"LicenseShortName\":{\"value\":\"CC BY 4.0\"},"
                + "\"LicenseUrl\":{\"value\":\"https://creativecommons.org/licenses/by/4.0/\"}}}";
        return "\"" + file.replace(" ", "_") + "\":{\"title\":\"" + file
                + "\",\"imageinfo\":[" + info + "]}";
    }

    private record TestClient(CommonsImageService service, MockRestServiceServer server) { }
}
