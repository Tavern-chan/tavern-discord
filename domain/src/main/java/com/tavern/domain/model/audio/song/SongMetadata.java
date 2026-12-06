package com.tavern.domain.model.audio.song;

import java.time.Duration;

public interface SongMetadata {
    String getId();
    String getTitle();
    String getArtist();
    Duration getCurrentTime();
    Duration getDuration();
    boolean isStream();
    String getUri();
    String getArtworkUrl();
}
