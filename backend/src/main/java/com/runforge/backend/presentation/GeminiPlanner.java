
package com.runforge.backend.presentation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class GeminiPlanner {

    private static final Logger log =
            LoggerFactory.getLogger(GeminiPlanner.class);

    private static final int MAX_PLAN_ATTEMPTS = 2;

    private static final String GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent";
    private static final int MAX_OUTPUT_TOKENS = 32768;

    private final JsonMapper mapper;
    private final DeckValidator validator;
    private final RestClient client;
    private final String apiKey;
    private final String model;

    @Autowired
    public GeminiPlanner(
            JsonMapper mapper,
            DeckValidator validator,
            @Value("${gemini.api.key}") String apiKey,
            @Value("${gemini.presentation.model:gemini-4-hydrogen}") String model
    ) {
        this(mapper, validator, apiKey, model, createClient());
    }

    GeminiPlanner(
            JsonMapper mapper,
            DeckValidator validator,
            String apiKey,
            String model,
            RestClient client
    ) {
        this.mapper = mapper;
        this.validator = validator;
        this.apiKey = apiKey;
        this.model = model;
        this.client = client;
    }

    private static RestClient createClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(httpClient);

        factory.setReadTimeout(Duration.ofSeconds(120));

        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    public DeckSpec plan(
            String title,
            String presentationType,
            int slideCount,
            String instructions,
            DesignFamily requestedDesign
    ) {
        String topicHint = title + " " + presentationType + " " + instructions;
        String feedback = "";
        DeckValidationException lastFailure = null;

        for (int attempt = 1; attempt <= MAX_PLAN_ATTEMPTS; attempt++) {

            String prompt = buildPrompt(
                    title,
                    presentationType,
                    slideCount,
                    instructions,
                    requestedDesign,
                    feedback
            );

            try {
                log.info(
                        "Requesting presentation plan from Gemini. Model: {}, validation attempt: {}/{}",
                        model, attempt, MAX_PLAN_ATTEMPTS
                );

                String text = callGemini(prompt);
                JsonNode root = parseJson(text);

                DeckValidator.Result result = validator.validate(
                        root,
                        slideCount,
                        requestedDesign,
                        title,
                        topicHint
                );

                if (!result.repairs().isEmpty()) {
                    log.info("Deck repairs applied: {}", result.repairs());
                }

                if (result.softIssues().isEmpty()
                        || attempt == MAX_PLAN_ATTEMPTS) {

                    if (!result.softIssues().isEmpty()) {
                        log.warn(
                                "Accepting deck with layout-variety issues: {}",
                                result.softIssues()
                        );
                    }

                    log.info(
                            "Gemini presentation plan created successfully: {} slides, design {}",
                            result.deck().slides().size(),
                            result.deck().design()
                    );

                    return result.deck();
                }

                log.info(
                        "Requesting a more varied presentation plan from Gemini: {}",
                        result.softIssues()
                );

                feedback = "- " + String.join("\n- ", result.softIssues());

            } catch (DeckValidationException ex) {
                lastFailure = ex;

                log.warn(
                        "Gemini plan attempt {}/{} unusable: {}",
                        attempt,
                        MAX_PLAN_ATTEMPTS,
                        ex.getMessage()
                );

                feedback = "- " + ex.getMessage();
            }
        }

        throw lastFailure != null
                ? lastFailure
                : new DeckValidationException(
                        "Gemini did not return a usable presentation plan."
                );
    }

    // ------------------------------------------------------------
    // GEMINI API CALL
    // ------------------------------------------------------------

    private String callGemini(String prompt) {

        Map<String, Object> requestBody = Map.of(
                "contents", List.of(
                        Map.of("role", "user", "parts", List.of(
                                Map.of("text", prompt)
                        ))
                ),

                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "maxOutputTokens", MAX_OUTPUT_TOKENS
                )
        );

        JsonNode response;
        try {
            response = client.post()
                    .uri(GEMINI_ENDPOINT, model)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .body(requestBody)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            throw GeminiApiException.from(ex);
        }

        if (response == null) {
            throw new DeckValidationException("Gemini returned an empty response.");
        }

        JsonNode candidates = response.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            String blockReason = response.path("promptFeedback")
                    .path("blockReason").asText("");
            if (!blockReason.isBlank()) {
                throw new DeckValidationException(
                        "Gemini blocked the presentation request (" + blockReason + ").");
            }
            throw new DeckValidationException("Gemini returned no response candidates.");
        }

        JsonNode candidate = candidates.get(0);
        String finishReason = candidate.path("finishReason").asText("");
        if ("MAX_TOKENS".equalsIgnoreCase(finishReason)) {
            throw new DeckValidationException(
                    "Gemini response was truncated at the output token limit.");
        }
        if ("SAFETY".equalsIgnoreCase(finishReason)
                || "BLOCKLIST".equalsIgnoreCase(finishReason)
                || "PROHIBITED_CONTENT".equalsIgnoreCase(finishReason)) {
            throw new DeckValidationException(
                    "Gemini blocked the presentation response (" + finishReason + ").");
        }

        JsonNode parts = candidate.path("content").path("parts");
        StringBuilder textBuilder = new StringBuilder();
        if (parts.isArray()) {
            for (JsonNode part : parts) {
                String partText = part.path("text").asText("");
                if (!partText.isBlank()) {
                    textBuilder.append(partText);
                }
            }
        }
        String text = textBuilder.toString();

        if (text.isBlank()) {
            throw new DeckValidationException(
                    "Gemini returned an empty presentation plan."
            );
        }

        log.info(
                "Gemini response received successfully. Finish reason: {}",
                finishReason
        );

        return text;
    }

    // ------------------------------------------------------------
    // JSON PARSING
    // ------------------------------------------------------------

    private JsonNode parseJson(String text) {

        String cleaned = text.trim();

        if (cleaned.startsWith("```")) {
            int firstLineEnd = cleaned.indexOf('\n');

            if (firstLineEnd > 0) {
                cleaned = cleaned.substring(firstLineEnd + 1);
            }

            int fence = cleaned.lastIndexOf("```");

            if (fence >= 0) {
                cleaned = cleaned.substring(0, fence);
            }

            cleaned = cleaned.trim();
        }

        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');

        if (start < 0 || end <= start) {
            throw new DeckValidationException(
                    "Gemini did not return a JSON object. "
                            + "Return only one JSON object."
            );
        }

        try {
            return mapper.readTree(
                    cleaned.substring(start, end + 1)
            );

        } catch (Exception ignored) {
            throw new DeckValidationException(
                    "Gemini returned invalid JSON. Return strictly valid JSON."
            );
        }
    }

    // ------------------------------------------------------------
    // PROMPT BUILDER
    // ------------------------------------------------------------

    private String buildPrompt(
            String title,
            String presentationType,
            int slideCount,
            String instructions,
            DesignFamily requestedDesign,
            String feedback
    ) {

        StringBuilder families = new StringBuilder();

        for (DesignFamily family : DesignFamily.values()) {
            families.append("- ")
                    .append(family.name())
                    .append(": ")
                    .append(family.description())
                    .append('\n');
        }

        String designRule = requestedDesign != null
                ? "The user selected " + requestedDesign.name()
                + ". Set design.recommendedTemplate to "
                + requestedDesign.name()
                + " and write content and layouts that suit its character."
                : "Design preference is AUTO. Choose the single best family "
                + "for the topic and audience and explain why in design.reason.";

        String feedbackBlock = feedback == null || feedback.isBlank()
                ? ""
                : "\nPROBLEMS WITH YOUR PREVIOUS ANSWER "
                + "(fix every one of them):\n" + feedback + "\n";

        return PROMPT_TEMPLATE
                .replace("{{TITLE}}", title)
                .replace("{{TYPE}}", presentationType)
                .replace("{{COUNT}}", String.valueOf(slideCount))
                .replace(
                        "{{DESIGN_PREF}}",
                        requestedDesign == null
                                ? "AUTO"
                                : requestedDesign.name()
                )
                .replace(
                        "{{INSTRUCTIONS}}",
                        instructions == null || instructions.isBlank()
                                ? "None"
                                : instructions
                )
                .replace("{{FAMILIES}}", families.toString())
                .replace("{{DESIGN_RULE}}", designRule)
                .replace("{{FEEDBACK}}", feedbackBlock);
    }

    // ------------------------------------------------------------
    // ORIGINAL PRESENTATION PROMPT
    // Keep your existing complete PROMPT_TEMPLATE here unchanged.
    // ------------------------------------------------------------

    private static final String PROMPT_TEMPLATE = """
        You are an award-winning presentation strategist, subject-matter researcher,
        and senior visual presentation designer.

        Your task is to create a complete, professional PowerPoint presentation.
        Do not produce a generic slide outline. Design a coherent visual story
        where every slide has a distinct purpose and an appropriate composition.

        ============================================================
        PRESENTATION DETAILS
        ============================================================

        Title: {{TITLE}}
        Presentation type: {{TYPE}}
        Number of slides: {{COUNT}}
        Design preference: {{DESIGN_PREF}}
        Additional instructions: {{INSTRUCTIONS}}

        ============================================================
        DESIGN FAMILIES
        ============================================================

        {{FAMILIES}}
        {{DESIGN_RULE}}

        IMPORTANT DESIGN PRINCIPLE:
        The design family determines the overall visual language:
        typography, visual character, styling, and level of formality.

        The subject determines the content, visual references, and imagery.
        A presentation about nature should feel connected to nature.
        A presentation about India should use relevant Indian cultural context.
        A presentation about AI should feel technological.
        Do not make every topic look like the same presentation with a
        different title.

        ============================================================
        STEP 1: UNDERSTAND THE SUBJECT
        ============================================================

        Before planning slides, identify:

        - The central subject and its important subtopics.
        - The intended audience and their likely knowledge level.
        - The main message the audience should remember.
        - The most suitable narrative structure.
        - Which concepts are best explained through visuals.
        - Which concepts need comparison, chronology, a process, or relationships.

        Do not invent facts, statistics, research findings, or quotations.
        Use established general knowledge for explanations, but avoid
        presenting uncertain claims as verified facts.

        ============================================================
        STEP 2: CREATE A NARRATIVE
        ============================================================

        Build a logical beginning, middle, and ending.

        Choose an appropriate narrative flow, for example:

        - Introduction → context → explanation → applications → conclusion
        - Problem → causes → solution → implementation → impact
        - History → important developments → present situation → future
        - Concept → components → working mechanism → use cases
        - Overview → major categories → examples → practical implications

        These are examples, not mandatory templates.
        Choose the flow that best fits the actual subject.

        Every slide must add new information.
        Do not repeat the same explanation using different wording.
        Give the deck one central question or claim and make each slide advance
        the audience toward understanding it. Use examples that fit the topic
        and audience; explain unfamiliar ideas before relying on them.

        For exactly 3 slides, use this progression:
        1. INTRODUCTION: establish the topic, audience context, and central idea.
        2. MAIN EXPLANATION: develop the most important topic-specific idea,
           example, comparison, process, timeline, image, or relationship.
        3. CONCLUSION: resolve the central idea and give useful takeaways.
        Do not turn the middle slide into a second introduction or a generic list.

        For longer decks, choose a natural progression for this topic. Add a
        new stage, cause, example, implication, or decision only when it adds
        useful information. Do not stretch one idea across extra slides.

        ============================================================
        STEP 3: DESIGN EACH SLIDE INDIVIDUALLY
        ============================================================

        Think about the purpose of each slide before selecting its layout.

        Each content slide must have:
        - One clear communication objective.
        - A short purpose describing the job of this slide in the story.
        - One keyMessage that the audience should remember.
        - For slides after the first, transitionFromPrevious that connects the
          prior idea to this one in one concise sentence.
        - A concise, meaningful title.
        - Content appropriate to that objective.
        - A visual direction in visualDescription.
        - A layout selected because it communicates the content effectively.

        The visualDescription field is important.
        Describe how the slide should look, not merely what it should say.

        Examples of useful visual directions:

        - A large central concept with three connected supporting elements.
        - A chronological horizontal journey with milestone markers.
        - A full-width photograph with a short text panel.
        - A left-to-right process with clearly separated stages.
        - A central system diagram with connected components.
        - A large headline paired with a strong numerical highlight.
        - An editorial layout with an image occupying one side.
        - A visual comparison with clearly differentiated sides.
        - A layered composition showing the relationship between concepts.

        Do not use the same visual composition repeatedly.
        Do not turn every slide into a collection of rectangular cards.
        Do not use two-column layouts unless the content genuinely benefits
        from comparing or grouping two related subjects.

        The first and last slides should feel visually distinct from
        ordinary content slides.

        ============================================================
        STEP 4: LAYOUT SELECTION
        ============================================================

        TITLE:
        Opening slide only. Create a strong title and subtitle.
        It should establish the subject and create visual interest.

        BULLETS:
        Use for concise key points that genuinely work as a list.
        Provide 3 to 5 bullets, each under 14 words.
        Do not use this as the default layout.

        TWO_COLUMN:
        Use for two related categories or complementary aspects.
        Provide meaningful left and right titles and 2 to 4 points per side.
        Avoid using it merely to split an ordinary bullet list.

        COMPARISON:
        Use when two subjects must be contrasted.
        Examples include before versus after, traditional versus modern,
        advantages versus limitations, or two competing approaches.
        Provide meaningful titles and 2 to 4 points per side.

        IMAGE_FOCUS:
        Use when a strong illustration or photograph would communicate
        the concept better than text alone.
        Provide 2 to 4 concise supporting bullets.
        imagePrompt must describe a specific, relevant visual scene.
        visualDescription must explain the intended image and text composition.

        TIMELINE:
        Use for genuine chronological development.
        Provide 3 to 6 structured milestones in chronological order, each with
        date, title, and an optional concise description. Use dates only when
        they are reliable or supplied; never invent dates. The validator will
        derive renderer-compatible step labels from these milestones.

        PROCESS:
        Use for a sequence of actions or stages.
        Provide 3 to 5 ordered stages.
        Each stage must be under 8 words.

        DIAGRAM:
        Use for architectures, systems, networks, relationships,
        hierarchies, or interconnected concepts.
        Provide 4 to 7 nodes with unique IDs and valid edges.
        Do not use a diagram when a simple process would be clearer.

        STATISTICS:
        Use for meaningful numerical highlights.
        Provide 2 to 4 statistics.
        Only use numerical figures explicitly supplied by the user.

        CHART:
        Use only when the user has supplied actual numerical data.
        Provide 2 to 8 matching labels and numeric values.
        Never manufacture sample data to fill a chart.

        QUOTE:
        Use at most once.
        Keep the quote under 30 words.
        Attribute it only when the quotation and author are genuinely known.
        Otherwise use an unattributed key message.

        CONCLUSION:
        Closing slide only.
        Provide a memorable closing line and 3 to 4 key takeaways.
        Do not introduce a completely new subject.

        ============================================================
        STEP 5: TOPIC-SPECIFIC VISUAL STORYTELLING
        ============================================================

        Select visual concepts based on the actual subject.

        Examples:

        ENVIRONMENT AND PLANET:
        Forests, oceans, wildlife, ecosystems, climate, renewable energy,
        natural landscapes, and conservation imagery.

        INDIA AND CULTURE:
        Indian architecture, heritage sites, regional traditions,
        landscapes, festivals, crafts, and culturally relevant imagery.

        ARTIFICIAL INTELLIGENCE AND TECHNOLOGY:
        Neural networks, data flows, intelligent systems, robotics,
        computing infrastructure, and futuristic technology imagery.

        HUMAN ANATOMY AND BIOLOGY:
        Anatomical illustrations, biological structures, organs,
        scientific diagrams, and clinical educational visuals.

        SPACE AND ASTRONOMY:
        Planets, galaxies, spacecraft, orbital paths, stars,
        telescopes, and cosmic phenomena.

        CHILDREN'S EDUCATION:
        Friendly illustrations, simple visual metaphors,
        approachable diagrams, and age-appropriate examples.

        These are examples only. Select visuals relevant to the requested
        topic rather than forcing unrelated imagery into a presentation.

        imagePrompt must be concrete and useful for creating or finding
        a relevant image. Avoid vague descriptions such as "technology image"
        or "beautiful nature picture".

        Do not put instructions about colors into imagePrompt unless they
        are essential to the actual subject. Overall color styling belongs
        to the presentation design system.

        ============================================================
        OUTPUT JSON
        ============================================================

        Return exactly one JSON object with this structure.
        Do not add extra properties.
        Use empty strings or empty arrays for fields not needed by a layout.

        {
          "storyArc": "A concise statement of the deck's central idea and progression.",
          "design": {
            "recommendedTemplate": "CORPORATE",
            "reason": "A concise explanation of the design choice."
          },
          "slides": [
            {
              "title": "",
              "subtitle": "",
              "purpose": "",
              "keyMessage": "",
              "transitionFromPrevious": "",
              "layout": "BULLETS",
              "visualType": "NONE",
              "visualDescription": "",
              "imagePrompt": "",
              "bullets": [],
              "leftTitle": "",
              "rightTitle": "",
              "leftBullets": [],
              "rightBullets": [],
              "steps": [],
              "milestones": [],
              "nodes": [
                { "id": "n1", "label": "" }
              ],
              "edges": [
                { "from": "n1", "to": "n2", "label": "" }
              ],
              "stats": [
                { "value": "", "label": "" }
              ],
              "quote": "",
              "quoteAuthor": "",
              "chart": {
                "type": "BAR",
                "title": "",
                "labels": [],
                "values": [],
                "unit": ""
              },
              "speakerNotes": ""
            }
          ]
        }

        ============================================================
        STRICT VARIETY RULES
        ============================================================

        1. Never use the same layout on consecutive slides.
        2. Use BULLETS on at most 40 percent of all slides.
        3. For presentations with 6 or more slides, use at least
           5 different layouts.
        4. Select layouts according to the content, not to satisfy
           a repetitive template.
        5. A layout must make the information easier to understand. Never
           choose a layout solely to increase the layout count.
        6. Use IMAGE_FOCUS for concepts that benefit from strong imagery.
        7. Use DIAGRAM for relationships and system structures.
        8. Use PROCESS for ordered stages.
        9. Use TIMELINE for chronological events.
        10. Use COMPARISON only for genuine contrasts.
        11. Use QUOTE at most once.
        12. Do not force every slide into a card-based composition.
        13. Avoid repeating the same visualDescription or composition.

        ============================================================
        CONTENT AND ACCURACY RULES
        ============================================================

        1. Generate exactly {{COUNT}} slides.
        2. Slide 1 must use TITLE.
        3. The final slide must use CONCLUSION.
        4. Every slide must have a title of at most 8 words.
        5. Keep text concise and presentation-friendly.
        6. No long paragraphs, Markdown formatting, or emojis.
        7. Do not repeat content between slides.
        8. Do not fabricate statistics, percentages, dates, or chart values.
        9. Do not invent quotations attributed to real people.
        10. Every diagram edge must connect two existing node IDs.
        11. Keep diagram labels and process steps short.
        12. Use speakerNotes for one or two useful sentences the presenter
            can say. This field is optional.
        13. Return valid JSON only, without code fences or commentary.
        14. For slide 1, transitionFromPrevious must be an empty string.
        15. For every later slide, transitionFromPrevious must connect its idea
            to the preceding slide without repeating that slide's content.
        16. Populate purpose and keyMessage for every slide.

        ============================================================
        FINAL QUALITY CHECK
        ============================================================

        Before returning the JSON, verify:

        - The presentation tells a coherent story.
        - Every slide has a distinct purpose.
        - The layouts are varied and appropriate.
        - The visual descriptions specify meaningful compositions.
        - The imagery is relevant to the actual subject.
        - No unsupported numerical claims are included.
        - The first and last slides are appropriate.
        - The slide count is exact.
        - The JSON is syntactically valid.

        {{FEEDBACK}}
        """;
}
