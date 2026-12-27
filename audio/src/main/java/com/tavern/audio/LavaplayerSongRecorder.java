package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.format.AudioDataFormat;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.player.event.AudioEventAdapter;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.playback.AudioFrame;
import com.tavern.domain.model.audio.song.Song;
import com.tavern.domain.model.audio.song.SongLoadException;
import com.tavern.domain.model.audio.song.SongMetadata;
import com.tavern.domain.model.audio.song.SongRecorder;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Records songs by playing them on a private player and storing its output frames in the
 * {@link SavedSongAudioFormat}. Frames are pulled as fast as the track can be loaded, not in real time.
 */
public class LavaplayerSongRecorder implements SongRecorder {
    private static final XLogger logger = XLoggerFactory.getXLogger(LavaplayerSongRecorder.class);

    static final Duration RECORD_TIMEOUT = Duration.ofMinutes(20);
    private static final long PROVIDE_TIMEOUT_MILLIS = 1000;

    private final AudioPlayerManager audioPlayerManager;
    private final Duration recordTimeout;

    public LavaplayerSongRecorder(AudioPlayerManager audioPlayerManager) {
        this(audioPlayerManager, RECORD_TIMEOUT);
    }

    LavaplayerSongRecorder(AudioPlayerManager audioPlayerManager, Duration recordTimeout) {
        this.audioPlayerManager = audioPlayerManager;
        this.recordTimeout = recordTimeout;
    }

    @Override
    public SongMetadata record(Song song, Duration maxDuration, OutputStream out) throws IOException {
        Object orderingKey = new Object();
        List<AudioTrack> tracks = new LavaplayerSongReader(audioPlayerManager, orderingKey).read(song);
        if (1 != tracks.size()) {
            throw new SongLoadException("Only single songs can be saved, found %d".formatted(tracks.size()));
        }
        AudioTrack track = tracks.getFirst();
        if (track.getInfo().isStream) {
            throw new SongLoadException("Live streams can't be saved");
        }
        if (track.getDuration() > maxDuration.toMillis()) {
            throw new SongLoadException("Songs longer than %d minutes can't be saved".formatted(maxDuration.toMinutes()));
        }

        SongMetadata metadata = LavaplayerSongMetadata.of(track);
        AudioPlayer player = audioPlayerManager.createPlayer();
        RecordingListener listener = new RecordingListener();
        player.addListener(listener);
        try {
            AudioDataFormat format = audioPlayerManager.getConfiguration().getOutputFormat();
            SavedSongAudioFormat.Writer writer = new SavedSongAudioFormat.Writer(
                out, format.sampleRate, format.channelCount, format.chunkSampleCount
            );
            player.playTrack(track);
            drain(player, writer, maxDuration);
            writer.flush();

            if (null != listener.exception) {
                throw new SongLoadException("Failed to record '%s': %s"
                    .formatted(metadata.getTitle(), listener.exception.getMessage()), listener.exception);
            }
            if (0 == writer.getFrameCount()) {
                throw new SongLoadException("Failed to record '%s': no audio".formatted(metadata.getTitle()));
            }
            logger.debug("Recorded {} frames ({} ms) of '{}'", writer.getFrameCount(), writer.getDurationMillis(), metadata.getTitle());
            return metadata;
        } finally {
            player.destroy();
        }
    }

    private void drain(AudioPlayer player, SavedSongAudioFormat.Writer writer, Duration maxDuration) throws IOException {
        long deadline = System.nanoTime() + recordTimeout.toNanos();
        long maxFrames = maxDuration.toMillis() * 1000 / Math.max(1, frameMicros()) + 1;
        while (null != player.getPlayingTrack()) {
            if (System.nanoTime() - deadline > 0) {
                throw new SongLoadException("Timed out while recording the song");
            }
            AudioFrame frame;
            try {
                frame = player.provide(PROVIDE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException ex) {
                continue;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new SongLoadException("Interrupted while recording the song", ex);
            }
            if (null != frame) {
                writer.writeFrame(frame.getData());
                if (writer.getFrameCount() > maxFrames) {
                    throw new SongLoadException("The song is longer than %d minutes".formatted(maxDuration.toMinutes()));
                }
            }
        }
    }

    private long frameMicros() {
        AudioDataFormat format = audioPlayerManager.getConfiguration().getOutputFormat();
        return format.chunkSampleCount * 1_000_000L / format.sampleRate;
    }

    private static final class RecordingListener extends AudioEventAdapter {
        private volatile FriendlyException exception;

        @Override
        public void onTrackException(AudioPlayer player, AudioTrack track, FriendlyException exception) {
            this.exception = exception;
        }

        @Override
        public void onTrackStuck(AudioPlayer player, AudioTrack track, long thresholdMs) {
            logger.debug("Recording of '{}' is stuck for {} ms", track.getInfo().title, thresholdMs);
        }
    }
}
