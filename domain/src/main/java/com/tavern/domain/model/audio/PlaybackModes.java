package com.tavern.domain.model.audio;

import java.util.Objects;

public record PlaybackModes(RepeatOption repeat, ShuffleOption shuffle, boolean paused, long revision) {
    public PlaybackModes {
        Objects.requireNonNull(repeat);
        Objects.requireNonNull(shuffle);
        if (ShuffleOption.ONCE == shuffle) {
            throw new IllegalArgumentException("Playback modes can only contain persistent shuffle options");
        }
    }

    /**
     * Modes of a player that isn't paused
     */
    public PlaybackModes(RepeatOption repeat, ShuffleOption shuffle, long revision) {
        this(repeat, shuffle, false, revision);
    }
}
