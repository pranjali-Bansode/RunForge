package com.runforge.backend.document;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.Map;
import java.util.Set;

@Service
public class DocumentGenerationService {

    private final JsonMapper mapper;
    private final RestClient client = RestClient.create();

    @Value("${gemini.api.key}")
    private String apiKey;

    @Value("${gemini.api.model}")
    private String model;

    public DocumentGenerationService(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public byte[] generateDocument(DocumentRequest request) {

        String type = request.documentType().trim().toUpperCase();
        String template = request.template().trim().toUpperCase();

        if (!templateOptionsAreValid(type, template)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid document template."
            );
        }

        Map<String, String> details =
                request.details() == null ? Map.of() : request.details();

        String prompt = """
                You are a senior professional document designer and writer.

                Create a complete, polished document using the user's information.

                DOCUMENT TYPE: %s
                DOCUMENT TITLE: %s
                TEMPLATE: %s
                PURPOSE / DESCRIPTION: %s
                TONE: %s
                USER PROVIDED DETAILS:
                %s
                ADDITIONAL INSTRUCTIONS:
                %s

                STRICT RULES:
                - Use the information supplied by the user.
                - Never invent names, dates, addresses, qualifications,
                  employers, skills, achievements, budgets or statistics.
                - Omit unavailable information instead of making it up.
                - Do not repeat the same information in multiple sections.
                - Write complete, useful, specific content.
                - Use concise paragraphs and meaningful section headings.
                - Use bullet points for lists, responsibilities and action items.
                - Do not include Markdown code fences.
                - Return valid JSON only.

                DOCUMENT-SPECIFIC STRUCTURE:
                %s

                OUTPUT JSON:
                {
                  "title": "Document title",
                  "subtitle": "Optional subtitle",
                  "sections": [
                    {
                      "heading": "Section heading",
                      "content": "Section content. Use separate lines for bullet items."
                    }
                  ]
                }

                Do not put structural labels such as "Section 1" or
                "Content" into the actual document unless appropriate.
                """.formatted(
                type,
                request.title(),
                template,
                safe(request.description()),
                safe(request.tone() == null ? "Professional" : request.tone()),
                details.toString(),
                safe(request.additionalInstructions()),
                guidance(type)
        );

        String endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/"
                        + model + ":generateContent";

        Map<String, Object> body = Map.of(
                "contents", new Object[]{
                        Map.of("parts", new Object[]{
                                Map.of("text", prompt)
                        })
                },
                "generationConfig", Map.of(
                        "responseMimeType", "application/json"
                )
        );

        try {
            JsonNode response = client.post()
                    .uri(endpoint)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            JsonNode parts = response == null
                    ? null
                    : response.path("candidates").path(0)
                    .path("content").path("parts");

            if (parts == null || !parts.isArray() || parts.isEmpty()) {
                throw new IllegalStateException("Gemini returned no content.");
            }

            String text = parts.get(0).path("text").asText("");

            if (text.isBlank()) {
                throw new IllegalStateException("Generated content is empty.");
            }

            JsonNode generated = mapper.readTree(text);
            JsonNode sections = generated.path("sections");

            if (!sections.isArray() || sections.isEmpty()) {
                throw new IllegalStateException(
                        "Generated document has no sections."
                );
            }

            String generatedTitle =
                    generated.path("title").asText(request.title());

            String subtitle =
                    generated.path("subtitle").asText("");

            return createWordDocument(
                    request,
                    generatedTitle,
                    subtitle,
                    sections
            );

        } catch (RestClientResponseException ex) {
            System.err.println("Gemini error: " + ex.getResponseBodyAsString());

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Document generation service returned an error."
            );

        } catch (ResponseStatusException ex) {
            throw ex;

        } catch (Exception ex) {
            ex.printStackTrace();

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to generate document."
            );
        }
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "Not provided" : value;
    }

    private String guidance(String type) {
        return switch (type) {
            case "RESUME" -> """
                    RESUME:
                    Create an ATS-friendly resume.
                    Use sections in this order where information exists:
                    Professional Summary, Technical Skills, Work Experience,
                    Projects, Education, Certifications.
                    Use concise bullet points for responsibilities and projects.
                    Preserve exact names, dates, skills and qualifications.
                    Do not create fictional work experience.
                    """;

            case "REPORT" -> """
        PROFESSIONAL TECHNICAL REPORT:

        Generate a detailed, well-structured professional report.

        Required sections where relevant:
        1. Executive Summary
        2. Introduction
        3. Background
        4. Objectives
        5. Scope of the Report
        6. Detailed Analysis
        7. Findings
        8. Recommendations
        9. Future Scope
        10. Conclusion
        11. References

        Formatting requirements:
        - Use clear, descriptive section headings.
        - Number major sections consistently.
        - Use subsections such as 5.1 and 5.2 where appropriate.
        - Use bullet points for lists.
        - Include meaningful technical explanations.
        - Avoid repetitive content.
        - Provide substantial information, not one-line sections.
        - Keep the report formal and informative.
        - Do not invent statistics or references.
        """;

            case "LETTER" -> """
                    FORMAL LETTER:
                    Return these structural sections in order:
                    Sender Details, Date, Recipient Details, Subject,
                    Salutation, Body, Complimentary Closing, Signature.
                    Do not write report headings.
                    The body should contain natural, well-spaced paragraphs.
                    Do not invent missing contact details or dates.
                    """;

            case "PROPOSAL" -> """
                    BUSINESS PROPOSAL:
                    Include executive summary, problem or opportunity,
                    objectives, proposed solution, scope, deliverables,
                    methodology, timeline, resources, budget when supplied,
                    risks, expected outcomes and next steps.
                    """;

            case "MEETING NOTES" -> """
                    MEETING MINUTES:
                    Include meeting information, attendees, agenda,
                    discussion points, decisions, action items, owners,
                    deadlines when supplied, and next steps.
                    Make action items easy to scan.
                    """;

            default -> """
                    GENERAL DOCUMENT:
                    Use a logical title, introduction, descriptive sections,
                    relevant lists and a conclusion where appropriate.
                    """;
        };
    }

    private boolean templateOptionsAreValid(String type, String template) {
        return switch (type) {
            case "REPORT" -> Set.of(
                    "MODERN_BUSINESS", "CORPORATE_REPORT", "MINIMAL_REPORT"
            ).contains(template);

            case "RESUME" -> Set.of(
                    "ATS_CLASSIC", "MODERN_PROFESSIONAL", "EXECUTIVE"
            ).contains(template);

            case "LETTER" -> Set.of(
                    "FORMAL_LETTER", "EMAIL_STYLE"
            ).contains(template);

            case "PROPOSAL" -> Set.of(
                    "CORPORATE_PROPOSAL", "MODERN_CREATIVE", "STARTUP_PITCH"
            ).contains(template);

            case "MEETING NOTES" -> Set.of(
                    "PROFESSIONAL_MINUTES", "ACTION_TRACKER"
            ).contains(template);

            case "OTHER" -> Set.of("MINIMAL", "PROFESSIONAL").contains(template);

            default -> false;
        };
    }

    // --------------------------------------------------
    // WORD DOCUMENT SETUP
    // --------------------------------------------------

    private byte[] createWordDocument(
            DocumentRequest request,
            String title,
            String subtitle,
            JsonNode sections
    ) throws Exception {

        String type = request.documentType().toUpperCase();
        String template = request.template().toUpperCase();

        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            boolean resume = type.equals("RESUME");
            boolean letter = type.equals("LETTER");
            boolean report = type.equals("REPORT");
            boolean modern = template.equals("MODERN_BUSINESS");

            CTPageMar margins = doc.getDocument().getBody()
                    .addNewSectPr().addNewPgMar();

            margins.setTop(BigInteger.valueOf(resume ? 650 : 1000));
            margins.setBottom(BigInteger.valueOf(resume ? 650 : 1000));
            margins.setLeft(BigInteger.valueOf(resume ? 850 : 1100));
            margins.setRight(BigInteger.valueOf(resume ? 850 : 1100));

            if (!letter && !resume) {
                addHeader(doc, report ? "RUNFORGE  |  BUSINESS REPORT" : "RUNFORGE");
                addFooter(doc);
            }

            if (report && modern) {
                addReportCover(doc, title, subtitle);
            } else if (resume) {
                addResumeHeader(doc, request.details());
            } else if (letter) {
                // A letter starts directly with its sender details.
            } else {
                addDocumentTitle(doc, title, subtitle);
            }

            if (report) {
    addTableOfContents(doc, sections);
    renderReport(doc, sections);

} else if (letter) {
    renderLetter(doc, sections);

} else if (resume) {
    renderResume(doc, sections);

} else {
    renderProfessionalSections(doc, sections);
}

            doc.write(output);
            return output.toByteArray();
        }
    }

    // --------------------------------------------------
    // HEADERS AND FOOTERS
    // --------------------------------------------------

    private void addHeader(XWPFDocument doc, String text) {
        XWPFHeader header = doc.createHeader(HeaderFooterType.DEFAULT);
        XWPFParagraph p = header.createParagraph();
        p.setAlignment(ParagraphAlignment.RIGHT);

        XWPFRun r = p.createRun();
        r.setText(text);
        r.setFontFamily("Arial");
        r.setFontSize(8);
        r.setBold(true);
        r.setColor("526987");
    }

    private void addFooter(XWPFDocument doc) {
        XWPFFooter footer = doc.createFooter(HeaderFooterType.DEFAULT);
        XWPFParagraph p = footer.createParagraph();
        p.setAlignment(ParagraphAlignment.CENTER);

        XWPFRun r = p.createRun();
        r.setText("Generated with RunForge");
        r.setFontFamily("Arial");
        r.setFontSize(8);
        r.setColor("7B8494");
    }

    // --------------------------------------------------
    // REPORT COVER PAGE
    // --------------------------------------------------

    private void addReportCover(
            XWPFDocument doc,
            String title,
            String subtitle
    ) {
        XWPFParagraph spacer = doc.createParagraph();
        spacer.setSpacingBefore(1800);

        XWPFParagraph brand = doc.createParagraph();
        brand.setAlignment(ParagraphAlignment.CENTER);

        XWPFRun brandRun = brand.createRun();
        brandRun.setText("RUNFORGE");
        brandRun.setBold(true);
        brandRun.setFontSize(14);
        brandRun.setFontFamily("Arial");
        brandRun.setColor("3976B9");

        XWPFParagraph heading = doc.createParagraph();
        heading.setAlignment(ParagraphAlignment.CENTER);
        heading.setSpacingBefore(500);
        heading.setSpacingAfter(250);

        XWPFRun titleRun = heading.createRun();
        titleRun.setText(title);
        titleRun.setBold(true);
        titleRun.setFontSize(28);
        titleRun.setFontFamily("Arial");
        titleRun.setColor("17365D");

        if (!subtitle.isBlank()) {
            XWPFParagraph sub = doc.createParagraph();
            sub.setAlignment(ParagraphAlignment.CENTER);

            XWPFRun subRun = sub.createRun();
            subRun.setText(subtitle);
            subRun.setFontSize(13);
            subRun.setFontFamily("Arial");
            subRun.setColor("526987");
        }

        XWPFParagraph label = doc.createParagraph();
        label.setAlignment(ParagraphAlignment.CENTER);
        label.setSpacingBefore(500);

        XWPFRun labelRun = label.createRun();
        labelRun.setText("BUSINESS REPORT");
        labelRun.setBold(true);
        labelRun.setFontSize(11);
        labelRun.setFontFamily("Arial");
        labelRun.setColor("3976B9");

        doc.createParagraph().setPageBreak(true);
    }

    private void addDocumentTitle(
            XWPFDocument doc,
            String title,
            String subtitle
    ) {
        XWPFParagraph p = doc.createParagraph();
        p.setAlignment(ParagraphAlignment.CENTER);
        p.setSpacingBefore(250);
        p.setSpacingAfter(180);

        XWPFRun r = p.createRun();
        r.setText(title);
        r.setBold(true);
        r.setFontFamily("Arial");
        r.setFontSize(23);
        r.setColor("17365D");

        if (!subtitle.isBlank()) {
            XWPFParagraph sub = doc.createParagraph();
            sub.setAlignment(ParagraphAlignment.CENTER);

            XWPFRun sr = sub.createRun();
            sr.setText(subtitle);
            sr.setFontFamily("Arial");
            sr.setFontSize(11);
            sr.setColor("64748B");
        }
    }

    // --------------------------------------------------
    // RESUME HEADER
    // --------------------------------------------------

    private void addResumeHeader(
            XWPFDocument doc,
            Map<String, String> details
    ) {
        String name = details.getOrDefault("fullName", "");

        XWPFParagraph p = doc.createParagraph();
        p.setAlignment(ParagraphAlignment.CENTER);
        p.setSpacingAfter(70);

        XWPFRun r = p.createRun();
        r.setText(name.isBlank() ? "PROFESSIONAL RESUME" : name);
        r.setBold(true);
        r.setFontFamily("Arial");
        r.setFontSize(20);
        r.setColor("17365D");

        String[] contactKeys = {
                "email", "phone", "location", "linkedin", "github"
        };

        StringBuilder contact = new StringBuilder();

        for (String key : contactKeys) {
            String value = details.getOrDefault(key, "").trim();

            if (!value.isBlank()) {
                if (!contact.isEmpty()) {
                    contact.append("  |  ");
                }
                contact.append(value);
            }
        }

        if (!contact.isEmpty()) {
            XWPFParagraph cp = doc.createParagraph();
            cp.setAlignment(ParagraphAlignment.CENTER);
            cp.setSpacingAfter(180);

            XWPFRun cr = cp.createRun();
            cr.setText(contact.toString());
            cr.setFontFamily("Arial");
            cr.setFontSize(9);
            cr.setColor("526987");
        }
    }

    // --------------------------------------------------
    // REPORT RENDERER
    // --------------------------------------------------

    private void renderReport(XWPFDocument doc, JsonNode sections) {
        int number = 1;

        for (JsonNode section : sections) {
            String heading = section.path("heading").asText("").trim();
            String content = section.path("content").asText("").trim();

            if (heading.isBlank() && content.isBlank()) continue;

            if (!heading.isBlank()) {
                String formatted = heading.matches("^\\d+\\..*")
                        ? heading
                        : number++ + ". " + heading;

                addSectionHeading(doc, formatted, 15);
            }

            addContent(doc, content, 11, false);
        }
    }

    // --------------------------------------------------
    // RESUME RENDERER
    // --------------------------------------------------

    private void renderResume(XWPFDocument doc, JsonNode sections) {
        for (JsonNode section : sections) {
            String heading = section.path("heading").asText("").trim();
            String content = section.path("content").asText("").trim();

            if (heading.isBlank() && content.isBlank()) continue;

            if (!heading.isBlank()) {
                addResumeSectionHeading(doc, heading);
            }

            addContent(doc, content, 9, true);
        }
    }

    // --------------------------------------------------
    // LETTER RENDERER
    // --------------------------------------------------

    
private void renderLetter(XWPFDocument doc, JsonNode sections) {
    for (JsonNode section : sections) {
        String heading = section.path("heading").asText("")
                .trim().toLowerCase();

        String content = section.path("content").asText("").trim();

        if (content.isBlank()) continue;

        if (heading.contains("sender")) {
            addLetterLines(doc, content, true, 0, 0);

        } else if (heading.contains("date")) {
            addLetterLines(doc, content, false, 100, 180);

        } else if (heading.contains("recipient")) {
            addLetterLines(doc, content, false, 0, 140);

        } else if (heading.contains("subject")) {
            addLetterLines(doc, "Subject: " + content, true, 0, 180);

        } else if (heading.contains("salutation")) {
            addLetterLines(doc, content, false, 0, 150);

        } else if (heading.contains("body")) {
            addContent(doc, content, 11, false);

        } else if (heading.contains("closing")) {
            addLetterLines(doc, content, false, 160, 0);

        } else if (heading.contains("signature")) {
            addLetterLines(doc, content, false, 0, 0);

        } else {
            addContent(doc, content, 11, false);
        }
    }
}

private void addLetterLines(
        XWPFDocument doc,
        String content,
        boolean bold,
        int before,
        int after
) {
    String normalized = content
            .replace("\r\n", "\n")
            .replace('\r', '\n');

    String[] lines = normalized.split("\n");

    boolean firstLine = true;

    for (String line : lines) {
        line = line.trim();

        if (line.isBlank()) continue;

        XWPFParagraph p = doc.createParagraph();

        p.setAlignment(ParagraphAlignment.LEFT);
        p.setSpacingBefore(firstLine ? before : 0);
        p.setSpacingAfter(0);

        XWPFRun r = p.createRun();
        r.setText(line);
        r.setFontFamily("Arial");
        r.setFontSize(11);
        r.setBold(bold);
        r.setColor("222222");

        firstLine = false;
    }

    if (after > 0) {
        XWPFParagraph spacer = doc.createParagraph();
        spacer.setSpacingAfter(after);
    }
}


    // --------------------------------------------------
    // GENERAL PROFESSIONAL RENDERER
    // --------------------------------------------------

    private void renderProfessionalSections(
            XWPFDocument doc,
            JsonNode sections
    ) {
        for (JsonNode section : sections) {
            String heading = section.path("heading").asText("").trim();
            String content = section.path("content").asText("").trim();

            if (heading.isBlank() && content.isBlank()) continue;

            if (!heading.isBlank()) {
                addSectionHeading(doc, heading, 14);
            }

            addContent(doc, content, 11, false);
        }
    }

    // --------------------------------------------------
    // STYLED HEADINGS
    // --------------------------------------------------

   private void addSectionHeading(
        XWPFDocument doc,
        String text,
        int size
) {
    XWPFParagraph p = doc.createParagraph();

    // Initialize paragraph properties before using them
    if (!p.getCTP().isSetPPr()) {
        p.getCTP().addNewPPr();
    }

    p.setKeepNext(true);
    p.setSpacingBefore(260);
    p.setSpacingAfter(100);

    XWPFRun r = p.createRun();
    r.setText(text);
    r.setBold(true);
    r.setFontFamily("Arial");
    r.setFontSize(size);
    r.setColor("24527A");

    addBottomBorder(p);
}

    private void addResumeSectionHeading(
        XWPFDocument doc,
        String text
) {
    XWPFParagraph p = doc.createParagraph();

    if (!p.getCTP().isSetPPr()) {
        p.getCTP().addNewPPr();
    }

    p.setKeepNext(true);
    p.setSpacingBefore(150);
    p.setSpacingAfter(65);

    XWPFRun r = p.createRun();
    r.setText(text.toUpperCase());
    r.setBold(true);
    r.setFontFamily("Arial");
    r.setFontSize(10);
    r.setColor("17365D");

    addBottomBorder(p);
}

    private void addBottomBorder(XWPFParagraph paragraph) {
        CTPPr ppr = paragraph.getCTP().isSetPPr()
                ? paragraph.getCTP().getPPr()
                : paragraph.getCTP().addNewPPr();

        CTPBdr borders = ppr.isSetPBdr()
                ? ppr.getPBdr()
                : ppr.addNewPBdr();

        CTBorder border = borders.addNewBottom();
        border.setVal(STBorder.SINGLE);
        border.setSz(BigInteger.valueOf(6));
        border.setColor("B7C9DD");
        border.setSpace(BigInteger.valueOf(4));
    }

    // --------------------------------------------------
    // CONTENT / BULLET RENDERING
    // --------------------------------------------------

    private void addContent(
            XWPFDocument doc,
            String content,
            int fontSize,
            boolean compact
    ) {
        if (content == null || content.isBlank()) return;

        String normalized = content
                .replace("\r\n", "\n")
                .replace('\r', '\n');

        String[] lines = normalized.split("\n");

        for (String raw : lines) {
            String line = raw.trim();

            if (line.isBlank()) continue;

            boolean bullet = line.startsWith("- ")
                    || line.startsWith("• ")
                    || line.startsWith("* ");

            if (bullet) {
                line = line.substring(2).trim();
            }

            XWPFParagraph p = doc.createParagraph();
            p.setSpacingAfter(compact ? 35 : 110);
            

            if (bullet) {
                p.setIndentationLeft(compact ? 240 : 360);
                p.setFirstLineIndent(compact ? -140 : -180);
            }

            XWPFRun r = p.createRun();
            r.setText(bullet ? "•  " + line : line);
            r.setFontFamily("Arial");
            r.setFontSize(fontSize);
            r.setColor("333333");
        }
    }

    private void addPlainParagraph(
            XWPFDocument doc,
            String text,
            boolean bold,
            int before,
            int after
    ) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(before);
        p.setSpacingAfter(after);

        XWPFRun r = p.createRun();
        r.setText(text);
        r.setFontFamily("Arial");
        r.setFontSize(11);
        r.setBold(bold);
        r.setColor("333333");
    }

    
private void addTableOfContents(
        XWPFDocument doc,
        JsonNode sections
) {
    XWPFParagraph title = doc.createParagraph();
    title.setAlignment(ParagraphAlignment.CENTER);
    title.setSpacingBefore(200);
    title.setSpacingAfter(300);

    XWPFRun titleRun = title.createRun();
    titleRun.setText("TABLE OF CONTENTS");
    titleRun.setBold(true);
    titleRun.setFontFamily("Arial");
    titleRun.setFontSize(20);
    titleRun.setColor("17365D");

    int number = 1;

    for (JsonNode section : sections) {
        String heading = section.path("heading").asText("").trim();

        if (heading.isBlank()) continue;

        String formatted = heading.matches("^\\d+\\..*")
                ? heading
                : number++ + ". " + heading;

        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(140);
        p.setIndentationLeft(180);

        XWPFRun r = p.createRun();
        r.setText(formatted);
        r.setFontFamily("Arial");
        r.setFontSize(11);
        r.setColor("333333");
    }

    doc.createParagraph().setPageBreak(true);
}

}