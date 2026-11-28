package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.*;
import com.tavern.domain.model.audio.song.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Loads the audio tracks of a song. Create a new reader for every song that is loaded.
 */
public class LavaplayerSongReader implements SongReader {
    private static final String YOUTUBE_SEARCH_PREFIX = "ytsearch:";
    private static final Duration LOAD_TIMEOUT = Duration.ofSeconds(30);

    private final AudioPlayerManager audioPlayerManager;
    private final Object orderingKey;
    private final List<AudioTrack> tracks = new ArrayList<>();

    /**
     * @param audioPlayerManager Manager to load the tracks with
     * @param orderingKey Loads with the same ordering key are processed in order
     */
    public LavaplayerSongReader(AudioPlayerManager audioPlayerManager, Object orderingKey) {
        this.audioPlayerManager = audioPlayerManager;
        this.orderingKey = orderingKey;
    }

    /**
     * Load the tracks of a song, blocking until it's loaded
     * @return The loaded tracks
     * @throws SongLoadException If the song couldn't be found or loaded
     */
    public List<AudioTrack> read(Song song) {
        song.play(this);
        return getTracks();
    }

    @Override
    public void play(SavedSong song) {
        throw new UnsupportedOperationException("Saved songs aren't supported yet.");
    }

    @Override
    public void play(YoutubeSong song) {
        load(song.getUrl(), false);
    }

    @Override
    public void play(YoutubeSearchSong song) {
        load(YOUTUBE_SEARCH_PREFIX + song.getQuery(), true);
    }

    public List<AudioTrack> getTracks() {
        return List.copyOf(tracks);
    }

    private void load(String identifier, boolean firstResultOnly) {
        LoadResultHandler handler = new LoadResultHandler(identifier, firstResultOnly);
        Future<Void> result = audioPlayerManager.loadItemOrdered(orderingKey, identifier, handler);
        try {
            result.get(LOAD_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SongLoadException("Interrupted while loading '%s'".formatted(identifier), ex);
        } catch (ExecutionException ex) {
            throw new SongLoadException("Failed to load '%s'".formatted(identifier), ex.getCause());
        } catch (TimeoutException ex) {
            result.cancel(true);
            throw new SongLoadException("Timed out while loading '%s'".formatted(identifier), ex);
        }

        if (null != handler.error) {
            throw handler.error;
        }
        tracks.addAll(handler.loaded);
    }

    private static final class LoadResultHandler implements AudioLoadResultHandler {
        private final String identifier;
        private final boolean firstResultOnly;
        private final List<AudioTrack> loaded = new ArrayList<>();
        private SongLoadException error;

        private LoadResultHandler(String identifier, boolean firstResultOnly) {
            this.identifier = identifier;
            this.firstResultOnly = firstResultOnly;
        }

        @Override
        public void trackLoaded(AudioTrack track) {
            loaded.add(track);
        }

        @Override
        public void playlistLoaded(AudioPlaylist playlist) {
            if (playlist.getTracks().isEmpty()) {
                noMatches();
            } else if (firstResultOnly || playlist.isSearchResult()) {
                loaded.add(Objects.requireNonNullElse(playlist.getSelectedTrack(), playlist.getTracks().getFirst()));
            } else {
                loaded.addAll(playlist.getTracks());
            }
        }

        @Override
        public void noMatches() {
            error = new SongLoadException("No songs found for '%s'".formatted(identifier));
        }

        @Override
        public void loadFailed(FriendlyException exception) {
            error = new SongLoadException("Failed to load '%s': %s".formatted(identifier, exception.getMessage()), exception);
        }
    }
}
