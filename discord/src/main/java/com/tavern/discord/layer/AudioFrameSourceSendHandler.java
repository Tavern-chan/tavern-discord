package com.tavern.discord.layer;

import com.tavern.domain.model.audio.AudioFrameSource;
import net.dv8tion.jda.api.audio.AudioSendHandler;

import java.nio.ByteBuffer;

/**
 * Adapts a domain {@link AudioFrameSource} to a JDA {@link AudioSendHandler}
 */
final class AudioFrameSourceSendHandler implements AudioSendHandler {
    private final AudioFrameSource source;

    AudioFrameSourceSendHandler(AudioFrameSource source) {
        this.source = source;
    }

    @Override
    public boolean canProvide() {
        return source.canProvide();
    }

    @Override
    public ByteBuffer provide20MsAudio() {
        return source.provide20MsAudio();
    }

    @Override
    public boolean isOpus() {
        return source.isOpus();
    }
}
