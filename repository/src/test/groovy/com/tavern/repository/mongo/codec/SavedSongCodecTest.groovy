package com.tavern.repository.mongo.codec

import com.tavern.domain.model.audio.song.SavedSong
import com.tavern.domain.model.audio.song.SavedSongId
import com.tavern.domain.model.discord.UserId
import com.tavern.domain.model.guild.GuildId
import org.bson.BsonDocument
import org.bson.BsonDocumentReader
import org.bson.BsonDocumentWriter
import org.bson.Document
import org.bson.codecs.Codec
import org.bson.codecs.DecoderContext
import org.bson.codecs.EncoderContext
import org.bson.codecs.configuration.CodecConfigurationException
import org.bson.types.ObjectId
import spock.lang.Specification

import java.time.Duration
import java.time.Instant

class SavedSongCodecTest extends Specification {
    private static final String ID = new ObjectId().toHexString()
    private static final String AUDIO_ID = new ObjectId().toHexString()
    private static final Instant ADDED_AT = Instant.parse("2026-01-02T03:04:05.678Z")

    private final Codec<SavedSong> codec = TavernCodecRegistry.create().get(SavedSong)

    def "the registry provides the saved song codec"() {
        expect:
        codec instanceof SavedSongCodec
    }

    def "a saved song encodes to a document and decodes without losing fields"() {
        given:
        SavedSong song = new SavedSong(new SavedSongId(ID), new GuildId("guild"), "alias", "Title", "Artist",
            Duration.ofMillis(123456), "https://youtu.be/abc", "https://art", AUDIO_ID, new UserId("user"), ADDED_AT)

        when:
        BsonDocument document = encode(song)
        SavedSong decoded = decode(document)

        then:
        document == new Document("_id", new ObjectId(ID))
            .append("guildId", "guild")
            .append("alias", "alias")
            .append("title", "Title")
            .append("artist", "Artist")
            .append("durationMs", 123456L)
            .append("sourceUrl", "https://youtu.be/abc")
            .append("artworkUrl", "https://art")
            .append("audioId", new ObjectId(AUDIO_ID))
            .append("addedBy", "user")
            .append("addedAt", Date.from(ADDED_AT))
            .toBsonDocument()

        decoded.id == song.id
        decoded.guildId == song.guildId
        decoded.alias == song.alias
        decoded.title == song.title
        decoded.artist == song.artist
        decoded.duration == song.duration
        decoded.sourceUrl == song.sourceUrl
        decoded.artworkUrl == song.artworkUrl
        decoded.audioId == song.audioId
        decoded.addedBy == song.addedBy
        decoded.addedAt == song.addedAt
    }

    def "missing optional fields are omitted"() {
        given:
        SavedSong song = new SavedSong(new SavedSongId(ID), new GuildId("guild"), "alias", null, null,
            Duration.ZERO, null, null, AUDIO_ID, null, null)

        when:
        BsonDocument document = encode(song)
        SavedSong decoded = decode(document)

        then:
        document.keySet() == ["_id", "guildId", "alias", "durationMs", "audioId"] as Set
        decoded.title == null
        decoded.artworkUrl == null
        decoded.addedBy == null
        decoded.addedAt == null
        decoded.duration == Duration.ZERO
    }

    def "documents with null values, int durations and unknown fields decode"() {
        given:
        BsonDocument document = new Document("_id", new ObjectId(ID))
            .append("guildId", "guild")
            .append("alias", "alias")
            .append("title", null)
            .append("durationMs", 1000)
            .append("audioId", new ObjectId(AUDIO_ID))
            .append("addedBy", null)
            .append("addedAt", null)
            .append("unknown", new Document("nested", 1))
            .toBsonDocument()

        when:
        SavedSong decoded = decode(document)

        then:
        decoded.title == null
        decoded.duration == Duration.ofSeconds(1)
        decoded.addedBy == null
        decoded.addedAt == null
    }

    def "a document without a required field fails to decode"() {
        when:
        decode(new Document("_id", new ObjectId(ID)).append("guildId", "guild").append("alias", "alias").toBsonDocument())

        then:
        thrown(CodecConfigurationException)
    }

    private BsonDocument encode(SavedSong song) {
        BsonDocument document = new BsonDocument()
        codec.encode(new BsonDocumentWriter(document), song, EncoderContext.builder().build())
        return document
    }

    private SavedSong decode(BsonDocument document) {
        return codec.decode(new BsonDocumentReader(document), DecoderContext.builder().build())
    }
}
