package com.tavern.domain.model.audio.song;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Stores the recorded audio of saved songs.
 */
public interface SavedSongAudioStore {
    /**
     * Store new audio. Nothing is kept if the writer fails.
     * @param filename Descriptive name of the audio
     * @param writer Writes the audio to the store
     * @return The id of the stored audio
     * @throws IOException If the writer or the store fails
     */
    String upload(String filename, AudioWriter writer) throws IOException;

    /**
     * @param audioId The id of the stored audio
     * @return A stream of the audio, which the caller must close
     * @throws IOException If the audio doesn't exist or can't be read
     */
    InputStream open(String audioId) throws IOException;

    /**
     * Delete stored audio. Does nothing if it doesn't exist.
     * @param audioId The id of the stored audio
     */
    void delete(String audioId);

    @FunctionalInterface
    interface AudioWriter {
        void write(OutputStream out) throws IOException;
    }
}
