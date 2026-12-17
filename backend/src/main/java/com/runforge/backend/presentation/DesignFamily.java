
package com.runforge.backend.presentation;

import java.awt.Color;
import java.util.Locale;
import java.util.Optional;

/**
 * Seven supported design families with topic-aware color adaptation.
 *
 * Design family controls typography, background treatment and visual identity.
 * Topic controls the semantic color palette.
 */
public enum DesignFamily {

    FUTURISTIC_TECH(
            "Futuristic Tech",
            "Dark backgrounds, glowing accents and modern technology-inspired layouts.",
            true, BackgroundStyle.GRADIENT_GLOW, "Trebuchet MS", "Calibri",
            new Palette("#0B1020", "#151C36", "#7C5CFF", "#22D3EE", "#F5F7FF", "#9AA6C7")),

    CORPORATE(
            "Corporate",
            "Clean business layouts, structured information and restrained colors.",
            false, BackgroundStyle.FLAT_CLEAN, "Arial", "Calibri",
            new Palette("#F4F7FB", "#FFFFFF", "#1F3A5F", "#2E86DE", "#1B2433", "#5B6B82")),

    MINIMAL(
            "Minimal",
            "Spacious layouts, very little text and elegant typography.",
            false, BackgroundStyle.WHITESPACE, "Georgia", "Calibri",
            new Palette("#FAFAF7", "#EFEEE8", "#111111", "#D9480F", "#1A1A1A", "#6B6B6B")),

    ACADEMIC(
            "Academic",
            "Structured explanations, diagrams and a scholarly tone for teaching and research.",
            false, BackgroundStyle.PAPER, "Georgia", "Arial",
            new Palette("#FDFBF5", "#F1ECE0", "#7A1F2B", "#A67C00", "#231F20", "#62584F")),

    CREATIVE(
            "Creative",
            "Bold compositions, expressive colors and visual storytelling.",
            false, BackgroundStyle.BOLD_BLOCKS, "Verdana", "Trebuchet MS",
            new Palette("#FFF6EC", "#FFFFFF", "#F43F5E", "#F59E0B", "#1F1235", "#6B5B7B")),

    CYBERSECURITY(
            "Cybersecurity",
            "Dark technical layouts, network diagrams and threat-model visuals.",
            true, BackgroundStyle.TERMINAL_GRID, "Consolas", "Calibri",
            new Palette("#050A0E", "#0E1B17", "#00C853", "#FF3B5C", "#E6FFF3", "#7FA597")),

    SCIENTIFIC(
            "Scientific",
            "Research-oriented visuals, data presentation and structured explanations.",
            false, BackgroundStyle.GRAPH_PAPER, "Cambria", "Calibri",
            new Palette("#F3F8FB", "#FFFFFF", "#14508C", "#1AA382", "#12232E", "#52677A"));

    public enum BackgroundStyle {
        GRADIENT_GLOW,
        FLAT_CLEAN,
        WHITESPACE,
        PAPER,
        BOLD_BLOCKS,
        TERMINAL_GRID,
        GRAPH_PAPER
    }

    public record Palette(
            String background,
            String surface,
            String primary,
            String accent,
            String text,
            String muted
    ) {
        public static Color color(String hex) {
            return Color.decode(hex);
        }
    }

    private record TopicColors(String primary, String accent) {}

    private final String displayName;
    private final String description;
    private final boolean dark;
    private final BackgroundStyle backgroundStyle;
    private final String headingFont;
    private final String bodyFont;
    private final Palette palette;

    DesignFamily(
            String displayName,
            String description,
            boolean dark,
            BackgroundStyle backgroundStyle,
            String headingFont,
            String bodyFont,
            Palette palette
    ) {
        this.displayName = displayName;
        this.description = description;
        this.dark = dark;
        this.backgroundStyle = backgroundStyle;
        this.headingFont = headingFont;
        this.bodyFont = bodyFont;
        this.palette = palette;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public boolean isDark() {
        return dark;
    }

    public BackgroundStyle backgroundStyle() {
        return backgroundStyle;
    }

    public String headingFont() {
        return headingFont;
    }

    public String bodyFont() {
        return bodyFont;
    }

    public Palette palette() {
        return palette;
    }

    /**
     * Returns a palette adapted to the presentation topic.
     *
     * The selected family retains its background, surface, text and muted
     * colors. Only primary and accent colors adapt to the topic.
     */
    public Palette paletteForTopic(String topic) {
        TopicColors colors = detectTopicColors(topic);

        if (colors == null) {
            return palette;
        }

        return new Palette(
                palette.background(),
                palette.surface(),
                colors.primary(),
                colors.accent(),
                palette.text(),
                palette.muted()
        );
    }

    private TopicColors detectTopicColors(String topic) {
        String text = normalize(topic);

        // Space and astronomy.
        if (containsAny(text, "space", "universe", "cosmos", "astronomy",
                "astronaut", "planetary system", "solar system", "galaxy",
                "black hole", "mars mission", "satellite")) {
            return colors("#7657E8", "#27C7F5");
        }

        // Human anatomy and healthcare.
        if (containsAny(text, "anatomy", "human body", "human heart",
                "human brain", "medical", "healthcare", "medicine",
                "blood circulation", "organ system", "physiology",
                "cardiovascular", "hospital")) {
            return colors("#1769AA", "#E34B65");
        }

        // Environment, nature and sustainability.
        if (containsAny(text, "environment", "climate change", "global warming",
                "sustainability", "sustainable", "forest", "wildlife",
                "biodiversity", "ocean", "marine", "pollution", "ecosystem",
                "renewable energy", "conservation", "planet earth",
                "our planet", "responsibility")) {
            return colors("#16834A", "#20AFC1");
        }

        // India and Indian culture.
        if (containsAny(text, "incredible india", "india", "indian culture",
                "indian history", "indian heritage", "indian tourism",
                "indian tradition", "taj mahal", "rajasthan", "himalaya",
                "diwali", "independence day", "freedom struggle")) {
            return colors("#E87522", "#16834A");
        }

        // Artificial intelligence and technology.
        if (containsAny(text, "artificial intelligence", "machine learning",
                "deep learning", "generative ai", "large language model",
                "neural network", "computer vision", "natural language processing",
                "robotics", "cloud computing", "blockchain", "software engineering",
                "internet of things", "technology", "automation", "data science")) {
            return colors("#526BFA", "#A855F7");
        }

        // Cybersecurity.
        if (containsAny(text, "cybersecurity", "cyber security", "hacking",
                "malware", "ransomware", "phishing", "network security",
                "data breach", "cryptography", "firewall", "threat detection")) {
            return colors("#00A878", "#FF526B");
        }

        // Children's education.
        if (containsAny(text, "children", "kids", "kindergarten",
                "primary school", "young learners", "alphabet",
                "early learning", "nursery education", "fun learning",
                "story for kids")) {
            return colors("#F05A8A", "#F5B82E");
        }

        // Business, finance and entrepreneurship.
        if (containsAny(text, "business", "finance", "financial",
                "investment", "banking", "entrepreneurship", "startup",
                "economics", "market analysis", "revenue", "management",
                "corporate strategy")) {
            return colors("#2457A7", "#16A085");
        }

        // Education and general science.
        if (containsAny(text, "science", "physics", "chemistry", "biology",
                "research", "experiment", "laboratory", "education",
                "academic", "university", "teaching", "mathematics")) {
            return colors("#1769AA", "#159B83");
        }

        return null;
    }

    private TopicColors colors(String primary, String accent) {
        return new TopicColors(primary, accent);
    }

    private static String normalize(String value) {
        return " " + (value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim()) + " ";
    }

    private static boolean containsAny(String text, String... needles) {
        for (String needle : needles) {
            if (text.contains(" " + needle + " ")) {
                return true;
            }
        }
        return false;
    }

    public static Optional<DesignFamily> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }

        String normalized = value.trim()
                .toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');

        for (DesignFamily family : values()) {
            if (family.name().equals(normalized)) {
                return Optional.of(family);
            }
        }

        return Optional.empty();
    }

    public static DesignFamily suggestFor(String topicText) {
        String text = normalize(topicText);

        if (containsAny(text, "cyber", "security", "threat", "malware",
                "ransomware", "phishing", "vulnerab", "encryption",
                "firewall", "penetration", "infosec")) {
            return CYBERSECURITY;
        }

        if (containsAny(text, "science", "scientific", "research", "biology",
                "chemistry", "physics", "experiment", "genom", "climate",
                "laborator", "clinical", "astronom", "neuroscience")) {
            return SCIENTIFIC;
        }

        if (containsAny(text, "artificial intelligence", "machine learning",
                " ai ", "cloud", "blockchain", "software", "robot",
                "quantum", " iot ", "automation", "algorithm", "neural",
                "technology")) {
            return FUTURISTIC_TECH;
        }

        if (containsAny(text, "academic", "lecture", "thesis", "course",
                "curriculum", "university", "education", "teaching",
                "literature", "syllabus", "students")) {
            return ACADEMIC;
        }

        if (containsAny(text, "brand", "marketing", "design", "creative",
                "campaign", "fashion", "music", "festival", "portfolio",
                "storytelling", "pitch")) {
            return CREATIVE;
        }

        return CORPORATE;
    }
}
