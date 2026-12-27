package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.container.common.OpusPacketRouter;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.sedmelluq.discord.lavaplayer.track.BaseAudioTrack;
import com.sedmelluq.discord.lavaplayer.track.playback.LocalAudioTrackExecutor;
import com.tavern.domain.model.audio.song.SavedSongAudioStore;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Plays saved song audio from the {@link SavedSongAudioStore}. The stored Opus packets are passed through without
 * re-encoding when they match the output format.
 */
public class SavedSongAudioTrack extends BaseAudioTrack {
    private final String audioId;
    private final SavedSongSourceManager sourceManager;

    public SavedSongAudioTrack(AudioTrackInfo trackInfo, String audioId, SavedSongSourceManager sourceManager) {
        super(trackInfo);
        this.audioId = audioId;
        this.sourceManager = sourceManager;
    }

    public String getAudioId() {
        return audioId;
    }

    @Override
    public void process(LocalAudioTrackExecutor executor) throws Exception {
        Playback playback = new Playback(executor);
        try {
            playback.open(0);
            executor.executeProcessingLoop(playback::read, playback::seek);
        } finally {
            playback.close();
        }
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new SavedSongAudioTrack(trackInfo, audioId, sourceManager);
    }

    private final class Playback {
        private final LocalAudioTrackExecutor executor;
        private SavedSongAudioFormat.Reader reader;
        private OpusPacketRouter router;

        private Playback(LocalAudioTrackExecutor executor) {
            this.executor = executor;
        }

        private void open(long frameIndex) throws IOException {
            closeReader();
            reader = new SavedSongAudioFormat.Reader(sourceManager.getAudioStore().open(audioId));
            if (null == router) {
                router = new OpusPacketRouter(executor.getProcessingContext(), reader.getSampleRate(), reader.getChannels());
            }
            reader.skipTo(frameIndex);
        }

        private void read() throws IOException, InterruptedException {
            int length;
            while ((length = reader.nextFrame()) >= 0) {
                router.process(ByteBuffer.wrap(reader.getBuffer(), 0, length));
            }
            router.flush();
        }

        private void seek(long position) throws IOException {
            // The audio store streams can't seek, so reopen the audio and skip to the frame
            open(reader.frameAt(position));
            router.seekPerformed(position, reader.getPositionMillis());
        }

        private void close() throws IOException {
            if (null != router) {
                router.close();
            }
            closeReader();
        }

        private void closeReader() throws IOException {
            if (null != reader) {
                reader.close();
                reader = null;
            }
        }
    }
}
