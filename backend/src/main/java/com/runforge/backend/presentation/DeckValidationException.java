package com.runforge.backend.presentation;

/**
 * Thrown when the AI response cannot be turned into a usable deck.
 * The message is written so it can be fed back to Gemini as a correction.
 */
public class DeckValidationException extends RuntimeException {

    public DeckValidationException(String message) {
        super(message);
    }
}
