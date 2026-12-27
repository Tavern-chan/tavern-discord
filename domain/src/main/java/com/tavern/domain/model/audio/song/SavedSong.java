package com.tavern.domain.model.audio.song;

import com.tavern.domain.model.IdentifiedDomainObject;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.guild.GuildId;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A song whose audio and metadata are stored by tavern, so it can be played without its original source.
 * Saved songs are identified within a guild by their alias.
 */
public final class SavedSong extends IdentifiedDomainObject<SavedSongId> implements Song {
    private final GuildId guildId;
    private final String alias;
    private final String title;
    private final String artist;
    private final Duration duration;
    private final String sourceUrl;
    private final String artworkUrl;
    private final String audioId;
    private final UserId addedBy;
    private final Instant addedAt;

    public SavedSong(
        SavedSongId id,
        GuildId guildId,
        String alias,
        String title,
        String artist,
        Duration duration,
        String sourceUrl,
        String artworkUrl,
        String audioId,
        UserId addedBy,
        Instant addedAt
    ) {
        super(id);
        this.guildId = Objects.requireNonNull(guildId, "guildId");
        this.alias = Objects.requireNonNull(alias, "alias");
        this.title = title;
        this.artist = artist;
        this.duration = Objects.requireNonNull(duration, "duration");
        this.sourceUrl = sourceUrl;
        this.artworkUrl = artworkUrl;
        this.audioId = Objects.requireNonNull(audioId, "audioId");
        this.addedBy = addedBy;
        this.addedAt = addedAt;
    }

    @Override
    public void play(SongReader player) {
        player.play(this);
    }

    public GuildId getGuildId() {
        return guildId;
    }

    public String getAlias() {
        return alias;
    }

    public String getTitle() {
        return title;
    }

    public String getArtist() {
        return artist;
    }

    public Duration getDuration() {
        return duration;
    }

    /**
     * @return The url the song was originally saved from
     */
    public String getSourceUrl() {
        return sourceUrl;
    }

    public String getArtworkUrl() {
        return artworkUrl;
    }

    /**
     * @return The id of the stored audio in the {@link SavedSongAudioStore}
     */
    public String getAudioId() {
        return audioId;
    }

    public UserId getAddedBy() {
        return addedBy;
    }

    public Instant getAddedAt() {
        return addedAt;
    }
}
