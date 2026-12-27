package com.tavern.domain.model.audio.song;

/**
 * Thrown when a saved song request is invalid. The message can be shown to users.
 */
public class SavedSongException extends RuntimeException {
    public SavedSongException(String message) {
        super(message);
    }

    public SavedSongException(String message, Throwable cause) {
        super(message, cause);
    }
}
