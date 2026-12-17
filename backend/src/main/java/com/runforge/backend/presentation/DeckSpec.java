package com.runforge.backend.presentation;

import java.util.List;

/**
 * A fully validated presentation plan, ready for rendering.
 *
 * @param title        the title the user typed
 * @param design       the design family that will drive the whole deck
 * @param designReason why this family was used (user choice or AI reasoning)
 * @param slides       exactly the requested number of slides; the first is
 *                     TITLE and the last is CONCLUSION
 */
public record DeckSpec(
        String title,
        DesignFamily design,
        String designReason,
        List<SlideSpec> slides,
        String storyArc
) {

    /** Backward-compatible constructor for plans created before story metadata. */
    public DeckSpec(
            String title,
            DesignFamily design,
            String designReason,
            List<SlideSpec> slides
    ) {
        this(title, design, designReason, slides, "");
    }

    public DeckSpec {
        title = title == null ? "" : title;
        designReason = designReason == null ? "" : designReason;
        slides = slides == null ? List.of() : List.copyOf(slides);
        storyArc = storyArc == null ? "" : storyArc;
    }
}
