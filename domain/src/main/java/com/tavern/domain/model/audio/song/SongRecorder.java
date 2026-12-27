package com.tavern.domain.model.audio.song;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Duration;

/**
 * Records the audio of a song so it can be played later without its original source.
 */
public interface SongRecorder {
    /**
     * Record a single, non-stream song.
     * @param song The song to record
     * @param maxDuration The longest song that may be recorded
     * @param out Receives the recorded audio
     * @return The metadata of the recorded song
     * @throws SongLoadException If the song can't be loaded, isn't a single song, is a stream or is too long
     * @throws IOException If writing the audio fails
     */
    SongMetadata record(Song song, Duration maxDuration, OutputStream out) throws IOException;
}
