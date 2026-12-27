package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.track.AudioItem;
import com.sedmelluq.discord.lavaplayer.track.AudioReference;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.tavern.domain.model.audio.song.SavedSong;
import com.tavern.domain.model.audio.song.SavedSongAudioStore;
import com.tavern.domain.model.audio.song.SavedSongId;
import com.tavern.domain.model.audio.song.SavedSongRepository;
import com.tavern.utilities.StringUtils;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * Loads saved songs, identified by {@value #PREFIX}{@code <saved song id>}, and plays their stored audio.
 */
public class SavedSongSourceManager implements AudioSourceManager {
    public static final String PREFIX = "tavern-saved:";

    private final SavedSongRepository repository;
    private final SavedSongAudioStore audioStore;

    public SavedSongSourceManager(SavedSongRepository repository, SavedSongAudioStore audioStore) {
        this.repository = repository;
        this.audioStore = audioStore;
    }

    public static String identifier(SavedSongId id) {
        return PREFIX + id.getId();
    }

    @Override
    public String getSourceName() {
        return "tavern-saved";
    }

    @Override
    public AudioItem loadItem(AudioPlayerManager manager, AudioReference reference) {
        if (null == reference.identifier || !reference.identifier.startsWith(PREFIX)) {
            return null;
        }
        String id = reference.identifier.substring(PREFIX.length());
        if (StringUtils.isNullOrBlank(id)) {
            return AudioReference.NO_TRACK;
        }
        return repository.get(new SavedSongId(id))
            .<AudioItem>map(song -> new SavedSongAudioTrack(toTrackInfo(song), song.getAudioId(), this))
            .orElse(AudioReference.NO_TRACK);
    }

    @Override
    public boolean isTrackEncodable(AudioTrack track) {
        return true;
    }

    @Override
    public void encodeTrack(AudioTrack track, DataOutput output) throws IOException {
        output.writeUTF(((SavedSongAudioTrack) track).getAudioId());
    }

    @Override
    public AudioTrack decodeTrack(AudioTrackInfo trackInfo, DataInput input) throws IOException {
        return new SavedSongAudioTrack(trackInfo, input.readUTF(), this);
    }

    @Override
    public void shutdown() {
        // Nothing to release, the repository and store are owned by the application
    }

    SavedSongAudioStore getAudioStore() {
        return audioStore;
    }

    static AudioTrackInfo toTrackInfo(SavedSong song) {
        return new AudioTrackInfo(
            song.getTitle(),
            song.getArtist(),
            song.getDuration().toMillis(),
            identifier(song.getId()),
            false,
            song.getSourceUrl(),
            song.getArtworkUrl(),
            null
        );
    }
}
