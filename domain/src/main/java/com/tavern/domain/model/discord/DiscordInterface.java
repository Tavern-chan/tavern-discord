package com.tavern.domain.model.discord;

import com.tavern.domain.model.audio.AudioFrameSource;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.config.GuildConfig;

public interface DiscordInterface {
    GuildConfig newGuild(GuildId guildId);
    /**
     * Join (or move to) a voice channel and send audio from the given source
     */
    void joinVc(GuildId guildId, VoiceChannelId channelId, AudioFrameSource audioSource);
    void leaveVc(GuildId guildId);
}
