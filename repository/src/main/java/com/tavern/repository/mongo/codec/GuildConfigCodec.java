package com.tavern.repository.mongo.codec;

import com.tavern.domain.model.discord.ChannelId;
import com.tavern.domain.model.discord.Role;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.config.DrinkConfig;
import com.tavern.domain.model.guild.config.GuildConfig;
import org.bson.BsonReader;
import org.bson.BsonType;
import org.bson.BsonWriter;
import org.bson.codecs.Codec;
import org.bson.codecs.DecoderContext;
import org.bson.codecs.EncoderContext;

import static com.tavern.repository.mongo.codec.BsonValues.*;

/**
 * Guild configs in the {@code guild_configs} collection:
 * {@code {_id: guildId, commandPrefix?, drink?: {roleId?, campaignChannelId?}}}
 */
public final class GuildConfigCodec implements Codec<GuildConfig> {
    public static final String ID = "_id";
    public static final String COMMAND_PREFIX = "commandPrefix";
    public static final String DRINK = "drink";
    public static final String DRINK_ROLE_ID = "roleId";
    public static final String DRINK_CAMPAIGN_CHANNEL_ID = "campaignChannelId";

    @Override
    public void encode(BsonWriter writer, GuildConfig config, EncoderContext encoderContext) {
        writer.writeStartDocument();
        writer.writeString(ID, config.getId().getId());
        writeOptionalString(writer, COMMAND_PREFIX, config.getCommandPrefix().orElse(null));
        DrinkConfig drinkConfig = config.getDrinkConfig();
        if (null != drinkConfig) {
            writer.writeStartDocument(DRINK);
            writeOptionalString(writer, DRINK_ROLE_ID, null == drinkConfig.getRole() ? null : drinkConfig.getRole().role());
            writeOptionalString(writer, DRINK_CAMPAIGN_CHANNEL_ID,
                null == drinkConfig.getCampaignChannelId() ? null : drinkConfig.getCampaignChannelId().getId());
            writer.writeEndDocument();
        }
        writer.writeEndDocument();
    }

    @Override
    public GuildConfig decode(BsonReader reader, DecoderContext decoderContext) {
        String id = null;
        String commandPrefix = null;
        DrinkConfig drinkConfig = null;

        reader.readStartDocument();
        while (BsonType.END_OF_DOCUMENT != reader.readBsonType()) {
            switch (reader.readName()) {
                case ID -> id = reader.readString();
                case COMMAND_PREFIX -> commandPrefix = readOptionalString(reader);
                case DRINK -> drinkConfig = readDrinkConfig(reader);
                default -> reader.skipValue();
            }
        }
        reader.readEndDocument();

        return new GuildConfig(new GuildId(required(id, ID)), drinkConfig, commandPrefix);
    }

    private static DrinkConfig readDrinkConfig(BsonReader reader) {
        if (BsonType.NULL == reader.getCurrentBsonType()) {
            reader.readNull();
            return null;
        }
        String roleId = null;
        String channelId = null;
        reader.readStartDocument();
        while (BsonType.END_OF_DOCUMENT != reader.readBsonType()) {
            switch (reader.readName()) {
                case DRINK_ROLE_ID -> roleId = readOptionalString(reader);
                case DRINK_CAMPAIGN_CHANNEL_ID -> channelId = readOptionalString(reader);
                default -> reader.skipValue();
            }
        }
        reader.readEndDocument();
        return new DrinkConfig(
            null == roleId ? null : new Role(roleId),
            null == channelId ? null : new ChannelId(channelId)
        );
    }

    @Override
    public Class<GuildConfig> getEncoderClass() {
        return GuildConfig.class;
    }
}
