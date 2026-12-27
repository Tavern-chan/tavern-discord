package com.tavern.repository.mongo.codec;

import com.tavern.domain.model.audio.song.SavedSong;
import com.tavern.domain.model.audio.song.SavedSongId;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.guild.GuildId;
import org.bson.BsonReader;
import org.bson.BsonType;
import org.bson.BsonWriter;
import org.bson.codecs.Codec;
import org.bson.codecs.DecoderContext;
import org.bson.codecs.EncoderContext;
import org.bson.types.ObjectId;

import java.time.Duration;
import java.time.Instant;

import static com.tavern.repository.mongo.codec.BsonValues.*;

/**
 * Saved songs in the {@code saved_songs} collection:
 * {@code {_id: ObjectId, guildId, alias, title?, artist?, durationMs, sourceUrl?, artworkUrl?, audioId: ObjectId, addedBy?, addedAt?}}
 */
public final class SavedSongCodec implements Codec<SavedSong> {
    public static final String ID = "_id";
    public static final String GUILD_ID = "guildId";
    public static final String ALIAS = "alias";
    public static final String TITLE = "title";
    public static final String ARTIST = "artist";
    public static final String DURATION_MS = "durationMs";
    public static final String SOURCE_URL = "sourceUrl";
    public static final String ARTWORK_URL = "artworkUrl";
    public static final String AUDIO_ID = "audioId";
    public static final String ADDED_BY = "addedBy";
    public static final String ADDED_AT = "addedAt";

    @Override
    public void encode(BsonWriter writer, SavedSong song, EncoderContext encoderContext) {
        writer.writeStartDocument();
        writer.writeObjectId(ID, new ObjectId(song.getId().getId()));
        writer.writeString(GUILD_ID, song.getGuildId().getId());
        writer.writeString(ALIAS, song.getAlias());
        writeOptionalString(writer, TITLE, song.getTitle());
        writeOptionalString(writer, ARTIST, song.getArtist());
        writer.writeInt64(DURATION_MS, null == song.getDuration() ? 0L : song.getDuration().toMillis());
        writeOptionalString(writer, SOURCE_URL, song.getSourceUrl());
        writeOptionalString(writer, ARTWORK_URL, song.getArtworkUrl());
        writer.writeObjectId(AUDIO_ID, new ObjectId(song.getAudioId()));
        writeOptionalString(writer, ADDED_BY, null == song.getAddedBy() ? null : song.getAddedBy().getId());
        writeOptionalDateTime(writer, ADDED_AT, song.getAddedAt());
        writer.writeEndDocument();
    }

    @Override
    public SavedSong decode(BsonReader reader, DecoderContext decoderContext) {
        String id = null;
        String guildId = null;
        String alias = null;
        String title = null;
        String artist = null;
        long durationMs = 0L;
        String sourceUrl = null;
        String artworkUrl = null;
        String audioId = null;
        String addedBy = null;
        Instant addedAt = null;

        reader.readStartDocument();
        while (BsonType.END_OF_DOCUMENT != reader.readBsonType()) {
            switch (reader.readName()) {
                case ID -> id = readObjectIdHex(reader);
                case GUILD_ID -> guildId = reader.readString();
                case ALIAS -> alias = reader.readString();
                case TITLE -> title = readOptionalString(reader);
                case ARTIST -> artist = readOptionalString(reader);
                case DURATION_MS -> durationMs = readLong(reader);
                case SOURCE_URL -> sourceUrl = readOptionalString(reader);
                case ARTWORK_URL -> artworkUrl = readOptionalString(reader);
                case AUDIO_ID -> audioId = readObjectIdHex(reader);
                case ADDED_BY -> addedBy = readOptionalString(reader);
                case ADDED_AT -> addedAt = readOptionalDateTime(reader);
                default -> reader.skipValue();
            }
        }
        reader.readEndDocument();

        return new SavedSong(
            new SavedSongId(required(id, ID)),
            new GuildId(required(guildId, GUILD_ID)),
            required(alias, ALIAS),
            title,
            artist,
            Duration.ofMillis(durationMs),
            sourceUrl,
            artworkUrl,
            required(audioId, AUDIO_ID),
            null == addedBy ? null : new UserId(addedBy),
            addedAt
        );
    }

    @Override
    public Class<SavedSong> getEncoderClass() {
        return SavedSong.class;
    }
}
