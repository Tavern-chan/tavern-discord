package com.tavern.domain.model.guild.config;

import com.tavern.domain.model.IdentifiedDomainObject;
import com.tavern.domain.model.guild.GuildId;
import jakarta.annotation.Nullable;

import java.util.Optional;

/**
 * All Configuration for a single guild
 */
public final class GuildConfig extends IdentifiedDomainObject<GuildId> {
    private final DrinkConfig drinkConfig;
    @Nullable
    private final String commandPrefix;

    public GuildConfig(GuildId guildId, DrinkConfig drinkConfig) {
        this(guildId, drinkConfig, null);
    }

    /**
     * @param commandPrefix Prefix of message commands in this guild, null to use the default
     */
    public GuildConfig(GuildId guildId, DrinkConfig drinkConfig, @Nullable String commandPrefix) {
        super(guildId);
        this.drinkConfig = drinkConfig;
        this.commandPrefix = commandPrefix;
    }

    public DrinkConfig getDrinkConfig() {
        return drinkConfig;
    }

    /**
     * @return Prefix of message commands in this guild, empty to use the default
     */
    public Optional<String> getCommandPrefix() {
        return Optional.ofNullable(commandPrefix);
    }

    /**
     * @return A copy of this config with the given message command prefix
     */
    public GuildConfig withCommandPrefix(@Nullable String commandPrefix) {
        return new GuildConfig(getId(), drinkConfig, commandPrefix);
    }
}
