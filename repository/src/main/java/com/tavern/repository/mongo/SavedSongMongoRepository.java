package com.tavern.repository.mongo;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;
import com.tavern.domain.model.audio.song.SavedSong;
import com.tavern.domain.model.audio.song.SavedSongAliasTakenException;
import com.tavern.domain.model.audio.song.SavedSongId;
import com.tavern.domain.model.audio.song.SavedSongRepository;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.repository.mongo.codec.SavedSongCodec;
import com.tavern.repository.mongo.codec.TavernCodecRegistry;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.tavern.repository.mongo.codec.SavedSongCodec.*;

/**
 * Stores saved song metadata in the {@code saved_songs} collection. Aliases are unique per guild. Documents are
 * mapped by {@link SavedSongCodec}, so the database must use the {@link TavernCodecRegistry}.
 */
public class SavedSongMongoRepository implements SavedSongRepository {
    public static final String COLLECTION = "saved_songs";

    private final MongoCollection<SavedSong> collection;

    public SavedSongMongoRepository(MongoDatabase database) {
        this.collection = database.getCollection(COLLECTION, SavedSong.class);
        collection.createIndex(
            Indexes.ascending(GUILD_ID, ALIAS),
            new IndexOptions().unique(true).name("guildId_alias_unique")
        );
    }

    @Override
    public Optional<SavedSong> get(SavedSongId id) {
        if (!ObjectId.isValid(id.getId())) {
            return Optional.empty();
        }
        return Optional.ofNullable(collection.find(Filters.eq(ID, new ObjectId(id.getId()))).first());
    }

    @Override
    public SavedSongId newId() {
        return new SavedSongId(new ObjectId().toHexString());
    }

    @Override
    public SavedSongId save(SavedSong song) {
        try {
            collection.replaceOne(Filters.eq(ID, new ObjectId(song.getId().getId())), song, new ReplaceOptions().upsert(true));
        } catch (MongoWriteException ex) {
            if (ErrorCategory.DUPLICATE_KEY == ErrorCategory.fromErrorCode(ex.getError().getCode())) {
                throw new SavedSongAliasTakenException(song.getAlias(), ex);
            }
            throw ex;
        }
        return song.getId();
    }

    @Override
    public Optional<SavedSong> findByAlias(GuildId guildId, String alias) {
        return Optional.ofNullable(collection.find(Filters.and(
                Filters.eq(GUILD_ID, guildId.getId()),
                Filters.eq(ALIAS, alias)
            )).first());
    }

    @Override
    public List<SavedSong> findByGuild(GuildId guildId) {
        return collection.find(Filters.eq(GUILD_ID, guildId.getId()))
            .sort(Sorts.ascending(ALIAS))
            .into(new ArrayList<>());
    }

    @Override
    public boolean delete(SavedSongId id) {
        if (!ObjectId.isValid(id.getId())) {
            return false;
        }
        return collection.deleteOne(Filters.eq(ID, new ObjectId(id.getId()))).getDeletedCount() > 0;
    }
}
