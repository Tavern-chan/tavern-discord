package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.tavern.domain.model.audio.song.SongMetadata;

public record LavaplayerSongMetadata(
    String id,
    String title,
    String artist,
    long length,
    boolean stream,
    String uri,
    String artworkUrl
) implements SongMetadata {

    public static LavaplayerSongMetadata of(AudioTrack track) {
        AudioTrackInfo info = track.getInfo();
        return new LavaplayerSongMetadata(info.identifier, info.title, info.author, info.length, info.isStream, info.uri, info.artworkUrl);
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
    public long getLength() {
        return length;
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
}
