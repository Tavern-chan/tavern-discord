package com.tavern.repository.mongo.codec

import com.tavern.domain.model.discord.ChannelId
import com.tavern.domain.model.discord.Role
import com.tavern.domain.model.guild.GuildId
import com.tavern.domain.model.guild.config.DrinkConfig
import com.tavern.domain.model.guild.config.GuildConfig
import org.bson.BsonDocument
import org.bson.BsonDocumentReader
import org.bson.BsonDocumentWriter
import org.bson.Document
import org.bson.codecs.Codec
import org.bson.codecs.DecoderContext
import org.bson.codecs.EncoderContext
import spock.lang.Specification

class GuildConfigCodecTest extends Specification {
    private final Codec<GuildConfig> codec = TavernCodecRegistry.create().get(GuildConfig)

    def "the registry provides the guild config codec"() {
        expect:
        codec instanceof GuildConfigCodec
    }

    def "a guild config encodes to a document and decodes"() {
        given:
        GuildConfig config = new GuildConfig(new GuildId("guild"), new DrinkConfig(new Role("role"), new ChannelId("channel")), "!")

        when:
        BsonDocument document = encode(config)
        GuildConfig decoded = decode(document)

        then:
        document == new Document("_id", "guild")
            .append("commandPrefix", "!")
            .append("drink", new Document("roleId", "role").append("campaignChannelId", "channel"))
            .toBsonDocument()
        decoded.id == config.id
        decoded.commandPrefix == Optional.of("!")
        decoded.drinkConfig.role == new Role("role")
        decoded.drinkConfig.campaignChannelId == new ChannelId("channel")
    }

    def "a config without a prefix or drink config omits them"() {
        given:
        GuildConfig config = new GuildConfig(new GuildId("guild"), null)

        when:
        BsonDocument document = encode(config)
        GuildConfig decoded = decode(document)

        then:
        document == new Document("_id", "guild").toBsonDocument()
        decoded.commandPrefix.isEmpty()
        decoded.drinkConfig == null
    }

    def "null values and unknown fields decode"() {
        given:
        BsonDocument document = new Document("_id", "guild")
            .append("commandPrefix", null)
            .append("drink", new Document("roleId", null).append("campaignChannelId", "channel").append("other", 1))
            .append("unknown", "value")
            .toBsonDocument()

        when:
        GuildConfig decoded = decode(document)

        then:
        decoded.commandPrefix.isEmpty()
        decoded.drinkConfig.role == null
        decoded.drinkConfig.campaignChannelId == new ChannelId("channel")
    }

    private BsonDocument encode(GuildConfig config) {
        BsonDocument document = new BsonDocument()
        codec.encode(new BsonDocumentWriter(document), config, EncoderContext.builder().build())
        return document
    }

    private GuildConfig decode(BsonDocument document) {
        return codec.decode(new BsonDocumentReader(document), DecoderContext.builder().build())
    }
}
