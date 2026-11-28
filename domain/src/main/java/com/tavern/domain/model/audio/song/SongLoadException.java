package com.tavern.domain.model.audio.song;

/**
 * Thrown when a song could not be found or loaded
 */
public class SongLoadException extends RuntimeException {
    public SongLoadException(String message) {
        super(message);
    }

    public SongLoadException(String message, Throwable cause) {
        super(message, cause);
    }
}
