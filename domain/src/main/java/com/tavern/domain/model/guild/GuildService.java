package com.tavern.domain.model.guild;

import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.discord.DiscordInterface;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.guild.config.*;
import com.tavern.domain.model.repository.GetOptions;

import java.util.LinkedList;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class GuildService {
    public static final int MAX_COMMAND_PREFIX_LENGTH = 5;

    private final DiscordInterface discordInterface;
    private final GuildConfigRepository guildConfigRepository;
    private final GuildServiceCache<GuildAudioPlayer> audioPlayerCache;

    public GuildService(DiscordInterface discordInterface, GuildConfigRepository guildConfigRepository, GuildServiceCache<GuildAudioPlayer> audioPlayerCache) {
        this.discordInterface = discordInterface;
        this.guildConfigRepository = guildConfigRepository;
        this.audioPlayerCache = audioPlayerCache;
    }

    public Set<GuildId> getInitializedGuilds() {
        return guildConfigRepository.getMany(new GetOptions()).into(new LinkedList<>()).stream()
            .map(GuildConfig::getId)
            .collect(Collectors.toSet());
    }

    public Guild get(GuildId guildId) {
        return new Guild(guildId, getOrCreateConfig(guildId), audioPlayerCache.getIfExists(guildId));
    }

    private GuildConfig getOrCreateConfig(GuildId guildId) {
        return guildConfigRepository.get(guildId).orElseGet(() -> {
            GuildConfig newConfig = discordInterface.newGuild(guildId);
            guildConfigRepository.save(newConfig);
            return newConfig;
        });
    }

    /**
     * @return The guild's message command prefix, empty if it uses the default. Never initializes the guild
     */
    public Optional<String> getCommandPrefix(GuildId guildId) {
        return guildConfigRepository.get(guildId).flatMap(GuildConfig::getCommandPrefix);
    }

    /**
     * Change the guild's message command prefix
     * @param prefix 1 to {@value MAX_COMMAND_PREFIX_LENGTH} characters without whitespace or backticks. Surrounding
     *               whitespace is ignored
     * @return The stored prefix
     * @throws GuildConfigException If the prefix is invalid
     */
    public String setCommandPrefix(GuildId guildId, String prefix) {
        String normalized = normalizeCommandPrefix(prefix);
        guildConfigRepository.save(getOrCreateConfig(guildId).withCommandPrefix(normalized));
        return normalized;
    }

    static String normalizeCommandPrefix(String prefix) {
        String normalized = null == prefix ? "" : prefix.strip();
        if (normalized.isEmpty()) {
            throw new GuildConfigException("The prefix can't be empty");
        }
        if (normalized.codePointCount(0, normalized.length()) > MAX_COMMAND_PREFIX_LENGTH) {
            throw new GuildConfigException("The prefix can be at most %d characters".formatted(MAX_COMMAND_PREFIX_LENGTH));
        }
        if (normalized.codePoints().anyMatch(c -> Character.isWhitespace(c) || '`' == c)) {
            throw new GuildConfigException("The prefix can't contain spaces or backticks");
        }
        return normalized;
    }

    /**
     * Get the guild's audio player, creating it if it doesn't exist yet
     */
    public GuildAudioPlayer getOrCreateAudioPlayer(GuildId guildId, UserId userId) {
        return audioPlayerCache.getOrCreate(guildId, userId);
    }

    public Optional<GuildAudioPlayer> getAudioPlayer(GuildId guildId) {
        return Optional.ofNullable(audioPlayerCache.getIfExists(guildId));
    }

}
