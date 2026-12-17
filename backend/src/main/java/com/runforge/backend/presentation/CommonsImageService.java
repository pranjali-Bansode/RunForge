package com.runforge.backend.presentation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class CommonsImageService {
    private static final Logger log = LoggerFactory.getLogger(CommonsImageService.class);
    private static final int MAX_IMAGES_PER_DECK = 8;
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_IMAGE_PIXELS = 40_000_000;
    private static final int MAX_CANDIDATES = 8;
    private static final int MAX_DOWNLOAD_CANDIDATES = 3;
    private static final int MAX_QUERIES_PER_SLIDE = 2;
    private static final long MIN_REQUEST_INTERVAL_MS = 1500;
    private static final long DEFAULT_RETRY_DELAY_MS = 5000;
    private static final long MAX_RETRY_DELAY_MS = 60_000;
    private static final Pattern TAGS = Pattern.compile("<[^>]*>");
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "by", "for", "from", "in", "into", "is", "its", "of", "on", "or", "the", "their", "there", "this", "to", "with", "that", "which", "while", "where", "image", "photo", "photograph", "picture", "view", "background", "foreground", "showing", "depicting", "featuring", "scene",
            "rich", "photographic", "collage", "celebrating", "highlighting", "showcasing", "diverse", "diversity", "interconnected", "web", "life", "beautiful", "stunning", "majestic", "amazing", "breathtaking", "vibrant", "colorful", "bright", "dramatic", "professional", "quality", "detailed", "realistic", "scenic");
    private static final Set<String> GENERIC_WORDS = Set.of(
            "photo", "photograph", "picture", "image", "collage", "nature", "landscape", "scenery", "environment", "planet", "world", "beautiful", "stunning", "majestic", "amazing", "breathtaking", "vibrant", "colorful", "bright", "dramatic", "professional", "quality", "detailed", "realistic", "scenic");

    private final RestClient client;
    private final JsonMapper mapper;
    private final long minimumRequestIntervalMs;
    private volatile long lastRequestAt;

    @Autowired
    public CommonsImageService(JsonMapper mapper) {
        this(mapper, createClient());
    }

    CommonsImageService(JsonMapper mapper, RestClient client) {
        this(mapper, client, MIN_REQUEST_INTERVAL_MS);
    }

    CommonsImageService(JsonMapper mapper, RestClient client, long minimumRequestIntervalMs) {
        this.mapper = mapper;
        this.client = client;
        this.minimumRequestIntervalMs = Math.max(0, minimumRequestIntervalMs);
    }

    private static RestClient createClient() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(20));
        return RestClient.builder().requestFactory(factory)
                .defaultHeader("User-Agent", "RunForgePresentationGenerator/1.0 (Wikimedia Commons image retrieval)")
                .defaultHeader("Accept", "application/json,image/jpeg,image/png,image/*;q=0.8")
                .build();
    }

    /** Backward-compatible byte-only API. */
    public Map<Integer, byte[]> fetchImages(DeckSpec deck) {
        Map<Integer, byte[]> result = new LinkedHashMap<>();
        fetchImageAssets(deck).forEach((index, asset) -> result.put(index, asset.bytes()));
        return result;
    }

    /** Fetches at most eight purposeful visuals, retaining only metadata returned by Commons. */
    public Map<Integer, ImageAsset> fetchImageAssets(DeckSpec deck) {
        Map<Integer, ImageAsset> assets = new LinkedHashMap<>();
        if (deck == null || deck.slides() == null) return assets;
        Set<String> usedImages = new HashSet<>();
        List<Path> localAssets = findLocalAssets();
        for (int i = 0; i < deck.slides().size() && assets.size() < MAX_IMAGES_PER_DECK; i++) {
            SlideSpec slide = deck.slides().get(i);
            if (slide == null) {
                log.warn("Image retrieval skipped null slide {}", i + 1);
                continue;
            }
            boolean promptPresent = !slide.imagePrompt().isBlank();
            boolean visualDescriptionPresent = !slide.visualDescription().isBlank();
            String eligibility = imageEligibilityReason(slide);
            if (eligibility != null) {
                log.info("Image retrieval skipped slide {} '{}' (layout={}, visualType={}, imagePromptPresent={}, visualDescriptionPresent={}): {}",
                        i + 1, slide.title(), slide.layout(), slide.visualType(), promptPresent,
                        visualDescriptionPresent, eligibility);
                continue;
            }
            log.info("Image retrieval eligible for slide {} '{}' (layout={}, visualType={}, imagePromptPresent={}, visualDescriptionPresent={})",
                    i + 1, slide.title(), slide.layout(), slide.visualType(), promptPresent,
                    visualDescriptionPresent);
            try {
                ImageAsset asset = findLocalAsset(slide, localAssets, usedImages);
                if (asset == null) asset = searchAndDownload(deck, slide, usedImages, i + 1);
                if (asset != null) {
                    assets.put(i, asset);
                    usedImages.add(imageIdentity(asset));
                    log.info("Image retrieval accepted slide {} '{}' ({} bytes, attribution fields: title={}, author={}, license={}, licenseUrl={})",
                            i + 1, slide.title(), asset.bytes().length,
                            !asset.title().isBlank(), !asset.author().isBlank(),
                            !asset.license().isBlank(), !asset.licenseUrl().isBlank());
                } else {
                    log.warn("Image retrieval found no acceptable image for slide {} '{}'", i + 1, slide.title());
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.warn("Wikimedia retrieval interrupted for slide {}", i + 1);
                break;
            } catch (Exception ex) {
                log.warn("Wikimedia retrieval failed for slide {}: {}", i + 1, safeMessage(ex));
            }
        }
        log.info("Wikimedia retrieved {} images for {} slides", assets.size(), deck.slides().size());
        return assets;
    }

    /** Place relevant named image files in backend/assets/presentation. */
    private List<Path> findLocalAssets() {
        for (Path directory : List.of(Path.of("assets", "presentation"), Path.of("backend", "assets", "presentation"))) {
            if (!Files.isDirectory(directory)) continue;
            try (var files = Files.list(directory)) {
                return files.filter(Files::isRegularFile)
                        .filter(path -> Set.of("jpg", "jpeg", "png", "gif", "bmp", "webp").contains(extension(path)))
                        .sorted().toList();
            } catch (Exception ex) {
                log.warn("Could not read local presentation asset directory {}", directory);
            }
        }
        return List.of();
    }

    private ImageAsset findLocalAsset(SlideSpec slide, List<Path> paths, Set<String> used) {
        Set<String> wanted = words(slide.title() + " " + slide.purpose() + " " + slide.keyMessage()
                + " " + slide.imagePrompt() + " " + slide.visualDescription());
        List<LocalCandidate> candidates = paths.stream().map(path -> new LocalCandidate(path,
                        words(path.getFileName().toString()).stream().filter(wanted::contains).count()))
                .filter(candidate -> candidate.matches() > 0)
                .sorted(Comparator.comparingLong(LocalCandidate::matches).reversed()).toList();
        for (LocalCandidate candidate : candidates) {
            String identity = candidate.path().toAbsolutePath().toString().toLowerCase(Locale.ROOT);
            if (used.contains(identity)) continue;
            try {
                byte[] bytes = Files.readAllBytes(candidate.path());
                if (!isValidImage(bytes)) continue;
                used.add(identity);
                return new ImageAsset(bytes, "", candidate.path().getFileName().toString(), "", "Local asset", "");
            } catch (Exception ex) {
                log.warn("Could not load local image asset {}", candidate.path());
            }
        }
        return null;
    }

    private String extension(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private record LocalCandidate(Path path, long matches) { }

    /** Returns a skip reason, or null when the layout and visual data request an image. */
    private String imageEligibilityReason(SlideSpec slide) {
        if (slide == null) return "slide is missing";
        boolean promptPresent = !slide.imagePrompt().isBlank();
        boolean descriptionPresent = !slide.visualDescription().isBlank();
        boolean explicitImage = promptPresent || descriptionPresent
                || slide.visualType() == VisualType.IMAGE;

        if (!explicitImage) return "no image prompt, image visual description, or IMAGE visual type";

        return switch (slide.layout()) {
            case TITLE, IMAGE_FOCUS, PROCESS -> promptPresent || descriptionPresent
                    ? null : "this layout requires an image prompt or visual description";
            case BULLETS, TWO_COLUMN, COMPARISON, CONCLUSION -> null;
            case TIMELINE, DIAGRAM, STATISTICS, CHART, QUOTE ->
                    "layout has no supporting-image placement";
        };
    }

    private ImageAsset searchAndDownload(DeckSpec deck, SlideSpec slide, Set<String> used,
                                         int slideNumber) throws Exception {
        for (String query : buildQueries(deck, slide)) {
            log.info("Wikimedia search for slide {} '{}' using query '{}'",
                    slideNumber, slide.title(), query);
            ImageAsset result = searchOnce(query, slide, used, slideNumber);
            if (result != null) return result;
        }
        return null;
    }

    private List<String> buildQueries(DeckSpec deck, SlideSpec slide) {
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        String presentationTitle = keywords(deck.title(), 2);
        String slideTitle = keywords(slide.title(), 2);
        String prompt = keywords(slide.imagePrompt(), 3);
        String visual = keywords(slide.visualDescription(), 3);
        String purpose = keywords(slide.purpose(), 2);
        String message = keywords(slide.keyMessage(), 2);
        String primary = combine(presentationTitle, slideTitle, prompt, visual, purpose, message, 16);
        if (!primary.isBlank()) queries.add(primary);
        String context = combine(presentationTitle, slideTitle, visual, purpose, message, prompt, 16);
        if (!context.isBlank()) queries.add(context);
        if (queries.isEmpty()) {
            String fallback = keywords(deck.title(), 6);
            if (!fallback.isBlank()) queries.add(fallback);
        }
        return queries.stream().limit(MAX_QUERIES_PER_SLIDE).toList();
    }

    private String keywords(String text, int limit) {
        if (text == null || text.isBlank()) return "";
        LinkedHashSet<String> words = new LinkedHashSet<>();
        for (String token : text.replaceAll("[^\\p{L}\\p{N}\\s-]", " ").split("\\s+")) {
            String lower = token.toLowerCase(Locale.ROOT);
            String normalized = normalizeToken(lower);
            if (token.length() > 1 && !STOP_WORDS.contains(lower) && !GENERIC_WORDS.contains(lower)) words.add(normalized);
            if (words.size() == limit) break;
        }
        return String.join(" ", words);
    }

    private String combine(String first, String second, int limit) {
        return combine(new String[]{first, second}, limit);
    }

    private String combine(String first, String second, String third, String fourth,
                           String fifth, String sixth, int limit) {
        return combine(new String[]{first, second, third, fourth, fifth, sixth}, limit);
    }

    private String combine(String[] values, int limit) {
        LinkedHashSet<String> words = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            for (String word : value.split("\\s+")) if (!word.isBlank()) words.add(word);
        }
        return words.stream().limit(limit).reduce((a, b) -> a + " " + b).orElse("");
    }

    private ImageAsset searchOnce(String query, SlideSpec slide, Set<String> used,
                                  int slideNumber) throws Exception {
        String url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch="
                + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&gsrnamespace=6&gsrlimit=" + MAX_CANDIDATES
                + "&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiurlwidth=1400"
                + "&iiextmetadatafilter=ImageDescription%7CObjectName%7CArtist%7CCredit%7CLicenseShortName%7CLicenseUrl"
                + "&format=json";
        String response = fetchResponse(url);
        if (response == null || response.isBlank()) {
            log.warn("Wikimedia returned an empty search response for slide {} '{}'",
                    slideNumber, slide.title());
            return null;
        }
        JsonNode pages = mapper.readTree(response).path("query").path("pages");
        if (!pages.isObject()) {
            log.info("Wikimedia returned no candidate pages for slide {} '{}'",
                    slideNumber, slide.title());
            return null;
        }
        List<Candidate> candidates = new ArrayList<>();
        int pageCount = pages.size();
        int noImageInfo = 0;
        int unsupported = 0;
        int duplicate = 0;
        int irrelevant = 0;
        for (JsonNode page : pages) {
            JsonNode infoArray = page.path("imageinfo");
            if (!infoArray.isArray() || infoArray.isEmpty()) {
                noImageInfo++;
                continue;
            }
            JsonNode info = infoArray.get(0);
            String fileTitle = page.path("title").asText("");
            JsonNode metadata = info.path("extmetadata");
            String objectName = metadataText(metadata, "ObjectName");
            String description = metadataText(metadata, "ImageDescription");
            String displayTitle = first(objectName, fileTitle.replaceFirst("^File:", ""));
            String originalUrl = info.path("url").asText("");
            String thumbnailUrl = info.path("thumburl").asText("");
            String imageUrl = first(thumbnailUrl, originalUrl);
            String sourceUrl = first(originalUrl, imageUrl);
            String originalMime = info.path("mime").asText("");
            String thumbnailMime = info.path("thumbmime").asText("");
            String mime = first(thumbnailMime, originalMime);
            String extension = fileExtension(imageUrl);
            boolean https = isHttps(imageUrl);
            boolean allowedHost = isCommonsHost(imageUrl);
            boolean supportedMime = supportedImageMime(mime);
            boolean supportedExtension = supportedImageExtension(extension);
            String rejectedBy = !https ? "URL is not HTTPS" : !allowedHost ? "host is not upload.wikimedia.org or commons.wikimedia.org"
                    : !supportedMime && !supportedExtension ? "MIME and file extension are unsupported" : null;
            if (rejectedBy != null) {
                unsupported++;
                log.warn("Wikimedia candidate metadata rejected: originalUrl={}, thumbnailUrl={}, mime={}, thumbnailMime={}, extension={}, https={}, condition={}",
                        safeUrl(originalUrl), safeUrl(thumbnailUrl), originalMime, thumbnailMime, extension, https, rejectedBy);
                continue;
            }
            log.info("Wikimedia candidate metadata accepted: originalUrl={}, thumbnailUrl={}, mime={}, thumbnailMime={}, extension={}, https={}",
                    safeUrl(originalUrl), safeUrl(thumbnailUrl), originalMime, thumbnailMime, extension, https);
            ImageAsset metadataAsset = new ImageAsset(new byte[0], sourceUrl, displayTitle,
                    metadataText(metadata, "Artist"), metadataText(metadata, "LicenseShortName"),
                    metadataText(metadata, "LicenseUrl"));
            String identity = identity(sourceUrl, fileTitle);
            if (used.contains(identity)) {
                duplicate++;
                continue;
            }
            String candidateText = displayTitle + " " + description + " " + fileTitle;
            int score = relevanceScore(slide, candidateText);
            // Commons search itself is relevance-ranked. Metadata does not always
            // repeat the query vocabulary, so use a small descriptive fallback
            // instead of rejecting every result on exact-token mismatch.
            if (score > 0 || hasDescriptiveMetadata(displayTitle, description)) {
                candidates.add(new Candidate(imageUrl, mime, identity, metadataAsset,
                        score, page.path("index").asInt(Integer.MAX_VALUE)));
            } else {
                irrelevant++;
            }
        }
        log.info("Wikimedia returned {} candidates for slide {} '{}': {} usable, {} missing image info, {} unsupported URL/MIME, {} duplicates, {} low-relevance",
                pageCount, slideNumber, slide.title(), candidates.size(), noImageInfo,
                unsupported, duplicate, irrelevant);
        candidates.sort(Comparator.comparingInt(Candidate::score).reversed()
                .thenComparingInt(Candidate::searchRank));
        int checked = 0;
        for (Candidate candidate : candidates) {
            if (checked++ >= MAX_DOWNLOAD_CANDIDATES) break;
            try {
                DownloadResult download = downloadImage(candidate.downloadUrl());
                byte[] bytes = download == null ? null : download.bytes();
                if (isValidImage(bytes)) {
                    log.info("Wikimedia download validated for slide {} '{}' (candidate {}, {} bytes, Content-Type={})",
                            slideNumber, slide.title(), checked, bytes.length, download.contentType());
                    return new ImageAsset(bytes, candidate.asset().sourceUrl(),
                            candidate.asset().title(), candidate.asset().author(), candidate.asset().license(),
                            candidate.asset().licenseUrl());
                }
                log.warn("Wikimedia candidate {} for slide {} '{}' download failed validation (Content-Type={})",
                        checked, slideNumber, slide.title(), download == null ? "missing/unsupported" : download.contentType());
            } catch (Exception ex) {
                log.warn("Wikimedia image candidate {} download failed for slide {} '{}': {}",
                        checked, slideNumber, slide.title(), safeMessage(ex));
            }
        }
        return null;
    }

    private int relevanceScore(SlideSpec slide, String candidateText) {
        Set<String> wanted = words(slide.title() + " " + slide.purpose() + " "
                + slide.keyMessage() + " " + slide.imagePrompt() + " " + slide.visualDescription());
        Set<String> found = words(candidateText);
        int matches = 0;
        for (String word : wanted) if (word.length() > 2 && found.contains(word)) matches++;
        return matches;
    }

    private Set<String> words(String text) {
        Set<String> result = new HashSet<>();
        if (text != null) for (String w : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", " ").split("\\s+"))
            if (w.length() > 1 && !STOP_WORDS.contains(w) && !GENERIC_WORDS.contains(w)) result.add(normalizeToken(w));
        return result;
    }

    private boolean hasDescriptiveMetadata(String title, String description) {
        Set<String> descriptive = words(title + " " + description);
        return descriptive.size() >= 2;
    }

    private String normalizeToken(String token) {
        if (token.length() > 4 && token.endsWith("ies")) return token.substring(0, token.length() - 3) + "y";
        if (token.length() > 4 && token.endsWith("s") && !token.endsWith("ss")) return token.substring(0, token.length() - 1);
        return token;
    }

    private String fetchResponse(String url) throws Exception {
        for (int attempt = 1; attempt <= 3; attempt++) {
            waitForSlot();
            try {
                return client.get().uri(URI.create(url)).retrieve().body(String.class);
            } catch (HttpClientErrorException.TooManyRequests ex) {
                if (attempt == 3) throw ex;
                Thread.sleep(retryDelay(ex, attempt));
            }
        }
        return null;
    }

    private synchronized void waitForSlot() throws InterruptedException {
        long wait = minimumRequestIntervalMs - (System.currentTimeMillis() - lastRequestAt);
        if (wait > 0) Thread.sleep(wait);
        lastRequestAt = System.currentTimeMillis();
    }

    private long retryDelay(HttpClientErrorException ex, int attempt) {
        long delay = DEFAULT_RETRY_DELAY_MS * attempt;
        String header = ex.getResponseHeaders() == null ? null : ex.getResponseHeaders().getFirst("Retry-After");
        if (header != null) try { delay = Long.parseLong(header.trim()) * 1000; }
        catch (NumberFormatException ignored) {
            try { delay = Duration.between(ZonedDateTime.now(), ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME)).toMillis(); }
            catch (Exception ignoredDate) { }
        }
        return Math.max(1000, Math.min(MAX_RETRY_DELAY_MS, delay));
    }

    private boolean isValidImage(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) return false;
        try (ByteArrayInputStream input = new ByteArrayInputStream(bytes)) {
            BufferedImage image = ImageIO.read(input);
            return image != null && image.getWidth() >= 300 && image.getHeight() >= 200
                    && (long) image.getWidth() * image.getHeight() <= MAX_IMAGE_PIXELS;
        } catch (Exception ex) { return false; }
    }

    private DownloadResult downloadImage(String imageUrl) {
        return client.get().uri(URI.create(imageUrl)).exchange((request, response) -> {
            if (!response.getStatusCode().is2xxSuccessful()) return null;
            String contentType = response.getHeaders().getContentType() == null ? "" : response.getHeaders().getContentType().toString();
            if (!supportedImageMime(contentType)) return new DownloadResult(null, contentType);
            long announcedLength = response.getHeaders().getContentLength();
            if (announcedLength > MAX_IMAGE_BYTES) return new DownloadResult(null, contentType);
            byte[] bytes = response.getBody().readNBytes(MAX_IMAGE_BYTES + 1);
            return new DownloadResult(bytes.length > MAX_IMAGE_BYTES ? null : bytes, contentType);
        });
    }

    private boolean validCommonsUrl(String value) {
        return isHttps(value) && isCommonsHost(value);
    }

    private boolean isHttps(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme());
        } catch (Exception ex) { return false; }
    }

    private boolean isCommonsHost(String value) {
        try {
            String host = URI.create(value).getHost();
            return host != null && (host.equalsIgnoreCase("upload.wikimedia.org") || host.equalsIgnoreCase("commons.wikimedia.org"));
        } catch (Exception ex) { return false; }
    }

    private boolean supportedImageMime(String value) {
        if (value == null) return false;
        String mime = value.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return Set.of("image/jpeg", "image/jpg", "image/png", "image/gif", "image/webp", "image/bmp").contains(mime);
    }

    private boolean supportedImageExtension(String extension) {
        return Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp").contains(extension.toLowerCase(Locale.ROOT));
    }

    private String fileExtension(String value) {
        try {
            String path = URI.create(value).getPath();
            if (path == null) return "";
            int dot = path.lastIndexOf('.');
            int slash = path.lastIndexOf('/');
            return dot > slash ? path.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        } catch (Exception ex) { return ""; }
    }

    private String safeUrl(String value) {
        if (value == null || value.isBlank()) return "[missing]";
        return value.length() <= 240 ? value : value.substring(0, 237) + "...";
    }

    private String metadataText(JsonNode metadata, String key) {
        String html = metadata.path(key).path("value").asText("");
        return HtmlUtils.htmlUnescape(TAGS.matcher(html).replaceAll(" ")).replaceAll("\\s+", " ").trim();
    }

    private String imageIdentity(ImageAsset asset) { return identity(asset.sourceUrl(), asset.title()); }
    private String identity(String url, String title) { return (url == null || url.isBlank() ? title : url).trim().toLowerCase(Locale.ROOT); }
    private String first(String a, String b) { return a == null || a.isBlank() ? b : a; }
    private String safeMessage(Exception ex) { return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage().replaceAll("https?://\\S+", "[url]"); }

    private record Candidate(String downloadUrl, String mime, String identity,
                             ImageAsset asset, int score, int searchRank) { }
    private record DownloadResult(byte[] bytes, String contentType) { }
}
