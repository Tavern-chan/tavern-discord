package com.tavern.repository.mongo;

import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.config.GuildConfig;
import com.tavern.domain.model.guild.config.GuildConfigRepository;
import com.tavern.domain.model.repository.GetOptions;
import com.tavern.domain.model.repository.RepositoryIterable;
import com.tavern.domain.model.repository.Sort;
import com.tavern.repository.mongo.codec.GuildConfigCodec;
import com.tavern.repository.mongo.codec.TavernCodecRegistry;
import org.bson.conversions.Bson;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static com.tavern.repository.mongo.codec.GuildConfigCodec.ID;

/**
 * Stores guild configs in the {@code guild_configs} collection, one document per guild with the guild id as its id.
 * Configs are looked up for every message command, so lookups are cached. Tavern is the only writer, so the cache
 * is kept up to date on save. Documents are mapped by {@link GuildConfigCodec}, so the database must use the
 * {@link TavernCodecRegistry}.
 */
public class GuildConfigMongoRepository implements GuildConfigRepository {
    public static final String COLLECTION = "guild_configs";

    private final MongoCollection<GuildConfig> collection;
    private final Map<GuildId, Optional<GuildConfig>> cache = new ConcurrentHashMap<>();

    public GuildConfigMongoRepository(MongoDatabase database) {
        this.collection = database.getCollection(COLLECTION, GuildConfig.class);
    }

    @Override
    public Optional<GuildConfig> get(GuildId guildId) {
        return cache.computeIfAbsent(guildId, id ->
            Optional.ofNullable(collection.find(Filters.eq(ID, id.getId())).first())
        );
    }

    @Override
    public RepositoryIterable<GuildConfig> getMany(GetOptions options) {
        FindIterable<GuildConfig> find = collection.find()
            .skip(Math.max(options.offset(), 0))
            .limit(Math.max(options.limit(), 0));
        if (!options.orderedSorts().isEmpty()) {
            find = find.sort(Sorts.orderBy(options.orderedSorts().stream().map(GuildConfigMongoRepository::toSort).toList()));
        }
        return new MongoRepositoryIterable<>(find);
    }

    private static Bson toSort(Sort sort) {
        String field = "id".equals(sort.field()) ? ID : sort.field();
        return Sort.Direction.DESC == sort.direction() ? Sorts.descending(field) : Sorts.ascending(field);
    }

    @Override
    public GuildId newId() {
        throw new UnsupportedOperationException("GuildId must be supplied");
    }

    @Override
    public GuildId save(GuildConfig config) {
        collection.replaceOne(Filters.eq(ID, config.getId().getId()), config, new ReplaceOptions().upsert(true));
        cache.put(config.getId(), Optional.of(config));
        return config.getId();
    }
}
