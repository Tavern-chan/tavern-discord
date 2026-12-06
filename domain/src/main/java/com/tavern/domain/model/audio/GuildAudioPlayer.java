package com.tavern.domain.model.audio;

import com.tavern.domain.model.audio.song.Song;
import com.tavern.domain.model.audio.song.SongMetadata;
import com.tavern.domain.model.discord.VoiceChannelId;
import jakarta.annotation.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public interface GuildAudioPlayer {
    void join(VoiceChannelId channelId);
    void leave();

    void stop();
    void pause();
    void resume();
    boolean isPaused();
    default void skip() {
        skip(1);
    }
    void skip(int skip);
    void remove(int start, int end);
    void clear();

    /**
     * Adds the song(s) to the end of the queue
     * @return The songs that were queued
     */
    List<SongMetadata> play(Song song);
    /**
     * Adds the song(s) to the start of the queue
     * @return The songs that were queued
     */
    List<SongMetadata> playNow(Song song);
    Optional<SongMetadata> nowPlaying();
    List<SongMetadata> getQueue();

    /**
     * Called when a different song starts playing (not on repeat-single restarts). Replaces any previous listener.
     * Runs on the audio player's thread, so it must not block.
     */
    void setSongStartListener(@Nullable Consumer<SongStartEvent> listener);
    Optional<Consumer<SongStartEvent>> getSongStartListener();
    PlaybackModes getPlaybackModes();

    void weave(Song song);
    void playMode(String category);
    void shuffle(ShuffleOption shuffleOption);
    void toggleShuffleMode();
    ShuffleOption getShuffleMode();
    void repeat(RepeatOption repeatOption);
    void nextRepeatMode();
    RepeatOption getRepeatMode();
}
