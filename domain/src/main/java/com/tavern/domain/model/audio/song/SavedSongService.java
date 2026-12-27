package com.tavern.domain.model.audio.song;

import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.guild.GuildId;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * Saves songs under a per guild alias, so they can be played later even if their source is gone.
 */
public class SavedSongService {
    private static final XLogger logger = XLoggerFactory.getXLogger(SavedSongService.class);

    public static final Duration MAX_DURATION = Duration.ofMinutes(70);
    public static final int MAX_ALIAS_LENGTH = 32;
    private static final Pattern ALIAS_PATTERN = Pattern.compile("^[a-z0-9_-]{1,%d}$".formatted(MAX_ALIAS_LENGTH));
    private static final Pattern URL_PATTERN = Pattern.compile("^https?://\\S+$", Pattern.CASE_INSENSITIVE);

    private final SavedSongRepository repository;
    private final SavedSongAudioStore audioStore;
    private final SongRecorder recorder;
    private final Executor executor;
    private final Clock clock;

    /**
     * @param executor Runs the recordings, which can take minutes
     */
    public SavedSongService(SavedSongRepository repository, SavedSongAudioStore audioStore, SongRecorder recorder, Executor executor) {
        this(repository, audioStore, recorder, executor, Clock.systemUTC());
    }

    public SavedSongService(SavedSongRepository repository, SavedSongAudioStore audioStore, SongRecorder recorder, Executor executor, Clock clock) {
        this.repository = repository;
        this.audioStore = audioStore;
        this.recorder = recorder;
        this.executor = executor;
        this.clock = clock;
    }

    /**
     * Record a song and save it under an alias.
     * @param guildId The guild to save the song in
     * @param alias The alias to save the song under
     * @param url The url of the song
     * @param userId The user who saves the song
     * @return The saved song, completed exceptionally with a {@link SavedSongException} or {@link SongLoadException}
     * if the song couldn't be recorded or saved
     * @throws SavedSongException If the alias or url is invalid, the alias is taken or too many songs are being saved
     */
    public CompletableFuture<SavedSong> add(GuildId guildId, String alias, String url, UserId userId) {
        String normalized = validateAlias(alias);
        String trimmedUrl = null == url ? "" : url.trim();
        if (!URL_PATTERN.matcher(trimmedUrl).matches()) {
            throw new SavedSongException("`%s` isn't a valid url".formatted(trimmedUrl));
        }
        if (repository.findByAlias(guildId, normalized).isPresent()) {
            throw new SavedSongAliasTakenException(normalized);
        }

        try {
            return CompletableFuture.supplyAsync(() -> record(guildId, normalized, trimmedUrl, userId), executor);
        } catch (RejectedExecutionException ex) {
            throw new SavedSongException("Too many songs are being saved, try again later", ex);
        }
    }

    /**
     * Delete a saved song and its audio.
     * @return The deleted song, empty if no song was saved under the alias
     */
    public Optional<SavedSong> remove(GuildId guildId, String alias) {
        Optional<SavedSong> song = find(guildId, alias);
        song.ifPresent(saved -> {
            // Delete the document first, so a failure can only leave unused audio behind and never a song without audio
            if (repository.delete(saved.getId())) {
                try {
                    audioStore.delete(saved.getAudioId());
                } catch (RuntimeException ex) {
                    logger.warn("Failed to delete the audio {} of saved song '{}'", saved.getAudioId(), saved.getAlias(), ex);
                }
            }
        });
        return song;
    }

    /**
     * @return The songs saved in the guild, sorted by alias
     */
    public List<SavedSong> list(GuildId guildId) {
        return repository.findByGuild(guildId).stream()
            .sorted(Comparator.comparing(SavedSong::getAlias))
            .toList();
    }

    /**
     * @return The song saved under the alias, empty if there is none
     */
    public Optional<SavedSong> find(GuildId guildId, String alias) {
        String normalized = normalizeAlias(alias);
        if (!ALIAS_PATTERN.matcher(normalized).matches()) {
            return Optional.empty();
        }
        return repository.findByAlias(guildId, normalized);
    }

    /**
     * @return The alias in the form it is stored in
     */
    public static String normalizeAlias(String alias) {
        return null == alias ? "" : alias.trim().toLowerCase(Locale.ROOT);
    }

    static String validateAlias(String alias) {
        String normalized = normalizeAlias(alias);
        if (!ALIAS_PATTERN.matcher(normalized).matches()) {
            throw new SavedSongException(
                "Aliases must be 1-%d characters of letters, numbers, `-` and `_`".formatted(MAX_ALIAS_LENGTH)
            );
        }
        return normalized;
    }

    private SavedSong record(GuildId guildId, String alias, String url, UserId userId) {
        AtomicReference<SongMetadata> metadata = new AtomicReference<>();
        String audioId;
        try {
            audioId = audioStore.upload(
                "%s/%s".formatted(guildId.getId(), alias),
                out -> metadata.set(recorder.record(new YoutubeSong(url), MAX_DURATION, out))
            );
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to record '%s'".formatted(url), ex);
        }

        try {
            SongMetadata recorded = metadata.get();
            SavedSong song = new SavedSong(
                repository.newId(),
                guildId,
                alias,
                recorded.getTitle(),
                recorded.getArtist(),
                recorded.getDuration(),
                url,
                recorded.getArtworkUrl(),
                audioId,
                userId,
                clock.instant()
            );
            song.setId(repository.save(song));
            logger.info("Saved '{}' as '{}' in guild {}", url, alias, guildId);
            return song;
        } catch (RuntimeException ex) {
            try {
                audioStore.delete(audioId);
            } catch (RuntimeException deleteEx) {
                ex.addSuppressed(deleteEx);
            }
            throw ex;
        }
    }
}
