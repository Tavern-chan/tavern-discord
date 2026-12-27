package com.tavern.domain.model.audio.song

import com.tavern.domain.model.discord.UserId
import com.tavern.domain.model.guild.GuildId
import spock.lang.Specification

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CompletionException

class SavedSongServiceTest extends Specification {
    private static final GuildId GUILD_ID = new GuildId("guild")
    private static final UserId USER_ID = new UserId("user")
    private static final String URL = "https://youtu.be/abc"
    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z")

    SavedSongRepository repository = Mock()
    SavedSongAudioStore audioStore = Mock()
    SongRecorder recorder = Mock()
    SavedSongService service = new SavedSongService(repository, audioStore, recorder, { it.run() }, Clock.fixed(NOW, ZoneOffset.UTC))

    def "adding a song records, uploads and saves it under the normalized alias"() {
        given:
        SongMetadata metadata = metadata()
        OutputStream out = new ByteArrayOutputStream()

        when:
        SavedSong song = service.add(GUILD_ID, "  My-Song ", URL, USER_ID).join()

        then:
        1 * repository.findByAlias(GUILD_ID, "my-song") >> Optional.empty()
        1 * audioStore.upload("guild/my-song", _) >> { String name, SavedSongAudioStore.AudioWriter writer ->
            writer.write(out)
            "audio"
        }
        1 * recorder.record({ it instanceof YoutubeSong && it.url == URL }, SavedSongService.MAX_DURATION, out) >> metadata
        1 * repository.newId() >> new SavedSongId("id")
        1 * repository.save({ SavedSong s -> s.alias == "my-song" && s.audioId == "audio" }) >> new SavedSongId("id")
        0 * audioStore.delete(_)

        song.id == new SavedSongId("id")
        song.guildId == GUILD_ID
        song.alias == "my-song"
        song.title == "Title"
        song.artist == "Artist"
        song.duration == Duration.ofSeconds(90)
        song.sourceUrl == URL
        song.artworkUrl == "https://art"
        song.addedBy == USER_ID
        song.addedAt == NOW
    }

    def "invalid aliases are rejected"() {
        when:
        service.add(GUILD_ID, alias, URL, USER_ID)

        then:
        thrown(SavedSongException)
        0 * audioStore.upload(_, _)

        where:
        alias << ["", "   ", "has space", "émoji", "a" * 33, null]
    }

    def "invalid urls are rejected"() {
        when:
        service.add(GUILD_ID, "song", url, USER_ID)

        then:
        thrown(SavedSongException)
        0 * audioStore.upload(_, _)

        where:
        url << ["not a url", "ftp://example.com/a", "", null]
    }

    def "taken aliases are rejected before recording"() {
        given:
        repository.findByAlias(GUILD_ID, "song") >> Optional.of(savedSong("song"))

        when:
        service.add(GUILD_ID, "SONG", URL, USER_ID)

        then:
        thrown(SavedSongAliasTakenException)
        0 * audioStore.upload(_, _)
    }

    def "the uploaded audio is deleted if saving fails"() {
        given:
        repository.findByAlias(GUILD_ID, "song") >> Optional.empty()
        audioStore.upload(_, _) >> { String name, SavedSongAudioStore.AudioWriter writer ->
            writer.write(new ByteArrayOutputStream())
            "audio"
        }
        recorder.record(_, _, _) >> metadata()
        repository.newId() >> new SavedSongId("id")
        repository.save(_) >> { throw new SavedSongAliasTakenException("song") }

        when:
        service.add(GUILD_ID, "song", URL, USER_ID).join()

        then:
        CompletionException ex = thrown()
        ex.cause instanceof SavedSongAliasTakenException
        1 * audioStore.delete("audio")
    }

    def "recording failures complete the future exceptionally"() {
        given:
        repository.findByAlias(GUILD_ID, "song") >> Optional.empty()
        audioStore.upload(_, _) >> { String name, SavedSongAudioStore.AudioWriter writer ->
            writer.write(new ByteArrayOutputStream())
            "audio"
        }
        recorder.record(_, _, _) >> { throw new SongLoadException("too long") }

        when:
        service.add(GUILD_ID, "song", URL, USER_ID).join()

        then:
        CompletionException ex = thrown()
        ex.cause instanceof SongLoadException
        0 * repository.save(_)
    }

    def "removing a song deletes its document before its audio"() {
        given:
        SavedSong song = savedSong("song")
        repository.findByAlias(GUILD_ID, "song") >> Optional.of(song)

        when:
        Optional<SavedSong> removed = service.remove(GUILD_ID, "Song")

        then:
        1 * repository.delete(song.id) >> true

        then:
        1 * audioStore.delete("audio-song")
        removed == Optional.of(song)
    }

    def "removing an unknown song does nothing"() {
        given:
        repository.findByAlias(GUILD_ID, "song") >> Optional.empty()

        expect:
        service.remove(GUILD_ID, "song").isEmpty()
        service.remove(GUILD_ID, "not valid").isEmpty()
    }

    def "songs are listed sorted by alias"() {
        given:
        repository.findByGuild(GUILD_ID) >> [savedSong("b"), savedSong("c"), savedSong("a")]

        expect:
        service.list(GUILD_ID)*.alias == ["a", "b", "c"]
    }

    private SongMetadata metadata() {
        return Stub(SongMetadata) {
            getTitle() >> "Title"
            getArtist() >> "Artist"
            getDuration() >> Duration.ofSeconds(90)
            getArtworkUrl() >> "https://art"
        }
    }

    private static SavedSong savedSong(String alias) {
        return new SavedSong(new SavedSongId("id-" + alias), GUILD_ID, alias, "Title", "Artist", Duration.ofSeconds(90),
            URL, null, "audio-" + alias, USER_ID, NOW)
    }
}
