package com.runforge.backend.presentation;

import java.util.Locale;
import java.util.Optional;

/**
 * The kind of visual a slide is planned around.
 */
public enum VisualType {
    NONE,
    ICON,
    IMAGE,
    CHART,
    PROCESS,
    TIMELINE,
    DIAGRAM;

    public static Optional<VisualType> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        for (VisualType type : values()) {
            if (type.name().equals(normalized)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
