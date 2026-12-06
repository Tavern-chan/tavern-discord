package com.tavern.domain.model.audio;

import com.tavern.domain.model.audio.song.SongMetadata;

import java.util.Objects;

public record SongStartEvent(SongMetadata song, PlaybackModes modes) {
    public SongStartEvent {
        Objects.requireNonNull(song);
        Objects.requireNonNull(modes);
    }
}