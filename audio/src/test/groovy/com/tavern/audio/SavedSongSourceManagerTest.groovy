package com.tavern.audio

import com.sedmelluq.discord.lavaplayer.track.AudioReference
import com.sedmelluq.discord.lavaplayer.track.AudioTrack
import com.tavern.domain.model.audio.song.SavedSong
import com.tavern.domain.model.audio.song.SavedSongAudioStore
import com.tavern.domain.model.audio.song.SavedSongId
import com.tavern.domain.model.audio.song.SavedSongRepository
import com.tavern.domain.model.discord.UserId
import com.tavern.domain.model.guild.GuildId
import spock.lang.Specification

import java.time.Duration
import java.time.Instant

class SavedSongSourceManagerTest extends Specification {
    SavedSongRepository repository = Mock()
    SavedSongAudioStore audioStore = Mock()
    SavedSongSourceManager sourceManager = new SavedSongSourceManager(repository, audioStore)

    def "saved song identifiers load a track with the stored metadata"() {
        given:
        SavedSong song = new SavedSong(new SavedSongId("abc"), new GuildId("guild"), "alias", "Title", "Artist",
            Duration.ofSeconds(90), "https://youtu.be/abc", "https://art", "audio", new UserId("user"), Instant.now())
        repository.get(new SavedSongId("abc")) >> Optional.of(song)

        when:
        def item = sourceManager.loadItem(null, new AudioReference("tavern-saved:abc", null))

        then:
        item instanceof SavedSongAudioTrack
        with((SavedSongAudioTrack) item) {
            audioId == "audio"
            info.title == "Title"
            info.author == "Artist"
            info.length == 90_000
            info.identifier == "tavern-saved:abc"
            !info.isStream
            info.uri == "https://youtu.be/abc"
            info.artworkUrl == "https://art"
            sourceManager.is(this.sourceManager)
        }
    }

    def "unknown saved songs have no matches"() {
        given:
        repository.get(_) >> Optional.empty()

        expect:
        sourceManager.loadItem(null, new AudioReference(identifier, null)) == AudioReference.NO_TRACK

        where:
        identifier << ["tavern-saved:missing", "tavern-saved:", "tavern-saved:  "]
    }

    def "other identifiers are left to other sources"() {
        when:
        def item = sourceManager.loadItem(null, new AudioReference("https://youtu.be/abc", null))

        then:
        item == null
        0 * repository.get(_)
    }

    def "tracks can be cloned to play them again"() {
        given:
        def track = new SavedSongAudioTrack(SavedSongSourceManager.toTrackInfo(new SavedSong(new SavedSongId("abc"),
            new GuildId("guild"), "alias", "Title", "Artist", Duration.ofSeconds(1), null, null, "audio", null, null)),
            "audio", sourceManager)

        when:
        AudioTrack clone = track.makeClone()

        then:
        clone instanceof SavedSongAudioTrack
        !clone.is(track)
        ((SavedSongAudioTrack) clone).audioId == "audio"
        clone.info.is(track.info)
        clone.position == 0
    }

    def "tracks are encoded and decoded"() {
        given:
        def track = new SavedSongAudioTrack(SavedSongSourceManager.toTrackInfo(new SavedSong(new SavedSongId("abc"),
            new GuildId("guild"), "alias", "Title", "Artist", Duration.ofSeconds(1), null, null, "audio", null, null)),
            "audio", sourceManager)
        def bytes = new ByteArrayOutputStream()

        when:
        sourceManager.encodeTrack(track, new DataOutputStream(bytes))
        def decoded = sourceManager.decodeTrack(track.info, new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())))

        then:
        sourceManager.isTrackEncodable(track)
        ((SavedSongAudioTrack) decoded).audioId == "audio"
    }
}
