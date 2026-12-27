package com.tavern.domain.model.audio.song;

/**
 * Thrown when an alias is already used by another saved song in the guild.
 */
public class SavedSongAliasTakenException extends SavedSongException {
    public SavedSongAliasTakenException(String alias) {
        super("A song named `%s` is already saved".formatted(alias));
    }

    public SavedSongAliasTakenException(String alias, Throwable cause) {
        super("A song named `%s` is already saved".formatted(alias), cause);
    }
}
