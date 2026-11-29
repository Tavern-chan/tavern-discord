package com.tavern.domain.model.audio;

import java.nio.ByteBuffer;

/**
 * Provides 20ms frames of audio to be sent to a voice channel
 */
public interface AudioFrameSource {
    /**
     * @return true if a frame of audio is available to be sent
     */
    boolean canProvide();

    /**
     * @return The next 20ms frame of audio. Only called after {@link #canProvide()} returned true
     */
    ByteBuffer provide20MsAudio();

    /**
     * @return true if the provided frames are already opus encoded
     */
    default boolean isOpus() {
        return true;
    }
}
