package com.tavern.repository.mongo.codec;

import com.mongodb.MongoClientSettings;
import org.bson.codecs.configuration.CodecRegistries;
import org.bson.codecs.configuration.CodecRegistry;

/**
 * Codecs of tavern's domain objects stored in MongoDB, on top of the driver's default codecs. Configure the client
 * with it ({@link MongoClientSettings.Builder#codecRegistry}) so the repositories can use typed collections.
 */
public final class TavernCodecRegistry {
    private TavernCodecRegistry() { }

    /**
     * @return Tavern's codecs followed by the driver's default codecs
     */
    public static CodecRegistry create() {
        return create(MongoClientSettings.getDefaultCodecRegistry());
    }

    /**
     * @return Tavern's codecs followed by the given codecs
     */
    public static CodecRegistry create(CodecRegistry defaults) {
        return CodecRegistries.fromRegistries(
            CodecRegistries.fromCodecs(new GuildConfigCodec(), new SavedSongCodec()),
            defaults
        );
    }
}
