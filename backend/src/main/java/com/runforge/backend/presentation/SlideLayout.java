package com.runforge.backend.presentation;

import java.util.Locale;
import java.util.Optional;

/**
 * Every slide layout the engine understands.
 * Each layout gets its own renderer in Phase 3.
 */
public enum SlideLayout {
    TITLE,
    BULLETS,
    TWO_COLUMN,
    COMPARISON,
    IMAGE_FOCUS,
    TIMELINE,
    PROCESS,
    DIAGRAM,
    STATISTICS,
    CHART,
    QUOTE,
    CONCLUSION;

    public static Optional<SlideLayout> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.trim()
                .toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        for (SlideLayout layout : values()) {
            if (layout.name().equals(normalized)) {
                return Optional.of(layout);
            }
        }
        return Optional.empty();
    }
}
