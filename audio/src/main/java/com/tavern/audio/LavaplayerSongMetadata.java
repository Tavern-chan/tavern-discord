package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.tavern.domain.model.audio.song.SongMetadata;

import java.time.Duration;

public record LavaplayerSongMetadata(
    String id,
    String title,
    String artist,
    long length,
    long position,
    boolean stream,
    String uri,
    String artworkUrl
) implements SongMetadata {

    public static LavaplayerSongMetadata of(AudioTrack track) {
        AudioTrackInfo info = track.getInfo();
        return new LavaplayerSongMetadata(info.identifier, info.title, info.author, info.length, track.getPosition(), info.isStream, info.uri, info.artworkUrl);
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public String getArtist() {
        return artist;
    }

    @Override
    public Duration getDuration() {
        return Duration.ofMillis(length);
    }

    @Override
    public boolean isStream() {
        return stream;
    }

    @Override
    public String getUri() {
        return uri;
    }

    @Override
    public String getArtworkUrl() {
        return artworkUrl;
    }

    @Override
    public Duration getCurrentTime() {
        return Duration.ofMillis(position);
    }
}
